//! The Flit receiving side: a TLS server that accepts uploads.
//!
//! The server owns four things: identity, sessions, the destination root, and
//! verification. It never trusts a declared size, never opens a path before
//! sanitizing it, and never renames a `.part` file into place until the hash
//! matches.
//!
//! TLS 1.3 only. The certificate is the device identity (see
//! `flit_crypto::TlsIdentity`), so a peer that pins the discovery fingerprint is
//! checking the same key it is talking to.

#![deny(missing_docs)]

mod consent;
mod http;
mod pin;
mod session;
mod share;

pub use consent::{Offer, OfferContext, OfferDecision, OfferGate};
pub use http::{ResponseBody, State};
pub use pin::{MAX_ATTEMPTS, PinError, PinGuard};
pub use session::{
    ACTIVE_WINDOW, ADMISSION_WINDOW, Commit, Item, PREPARE_ATTEMPTS, Session, Sessions,
    TextReceipt, WORK_DIR, is_sha256,
};
pub use share::{
    BrowserShare, DEFAULT_SHARE_TTL, MAX_SHARE_FILES, SHARE_PORT, ShareError, ShareFile,
};

use std::{
    future::Future,
    net::{IpAddr, Ipv4Addr, SocketAddr, UdpSocket},
    path::PathBuf,
    sync::{Arc, OnceLock},
    time::Duration,
};

use flit_api::{DEFAULT_ALIAS, DeviceType, Info, ItemKind, PROTO_VERSION, Phase, TLS_PORT, caps};
use flit_crypto::{Identity, TlsError};
use hyper::{Request, body::Incoming, service::service_fn};
use hyper_util::rt::TokioIo;
use rustls::{
    DigitallySignedStruct, DistinguishedName, Error as RustlsError, SignatureScheme,
    client::danger::HandshakeSignatureValid,
    crypto::WebPkiSupportedAlgorithms,
    pki_types::{CertificateDer, UnixTime},
    server::danger::{ClientCertVerified, ClientCertVerifier},
};
use tokio::net::{TcpListener, TcpStream};
use tokio_rustls::TlsAcceptor;

/// Capabilities this build can actually serve.
///
/// Deliberately not "everything in the spec": a peer that is told `pack` exists
/// will send a pack, so advertising it before it works is a lie the protocol has
/// no way to recover from.
#[must_use]
pub fn implemented_caps() -> Vec<String> {
    vec![
        caps::RESUME.to_string(),
        caps::PACK.to_string(),
        caps::VERIFY.to_string(),
        caps::TEXT.to_string(),
    ]
}

/// One file or text item that finished arriving.
///
/// `name` is what the sender asked for and `saved_as` is what is on disk; they
/// differ when two transfers offered the same name and the second one landed as
/// `report (2).pdf`. The shell shows the second, because that is the file the
/// person will find.
///
/// Text items are not written as visible files. Their `saved_as` carries the
/// offered label for sender compatibility, `text` holds the verified payload
/// and `id` is the hidden receipt id under `.flit/inbox/`.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ReceivedItem {
    /// Stable identity: the hidden receipt id for text, or `saved_as` for files.
    pub id: String,
    /// Name the sender asked for, relative to the destination root.
    pub name: String,
    /// Where a file landed, relative to the destination root; for text, the
    /// offered label (the payload itself lives in the hidden inbox).
    pub saved_as: String,
    /// Bytes the receiver verified.
    pub bytes: u64,
    /// File or inline text.
    pub kind: ItemKind,
    /// Verified UTF-8 payload for a text item; `None` for files.
    pub text: Option<String>,
    /// Name the sender announced when this item was accepted. Cosmetic.
    pub sender: Option<String>,
    /// Seconds since the Unix epoch when this item was committed.
    pub at: u64,
}

/// A whole transfer that finished arriving.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Received {
    /// The offer this transfer belongs to, as minted by [`Sessions::begin`].
    ///
    /// A UI that has been drawing progress for this number uses it to close the
    /// same row rather than open a second one for the arrival.
    pub offer_id: u64,
    /// Name the sender announced, when it announced one. Cosmetic and not
    /// trusted.
    pub alias: Option<String>,
    /// Fingerprint of the sender's key, when it presented one.
    pub fingerprint: Option<String>,
    /// Items that verified, sorted by the name that was offered.
    pub items: Vec<ReceivedItem>,
}

impl Received {
    /// Total bytes that landed.
    #[must_use]
    pub fn bytes(&self) -> u64 {
        self.items.iter().map(|item| item.bytes).sum()
    }
}

/// Where a finished receive is reported.
///
/// A closure rather than a trait, for the same reason as [`OfferGate`]: the
/// shell captures its own event sender and the server stays free of UI types.
pub type ReceiveSink = Arc<dyn Fn(Received) + Send + Sync>;

/// One snapshot of a receive that is still moving.
///
/// The server reports what it has written, not what the sender claims: the
/// counters come from the same writes that feed the hash. `phase` lets a shell
/// say "receiving" and then "verifying" without watching the byte count.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ReceiveSnapshot {
    /// The offer this session belongs to. Stable across a resume.
    pub offer_id: u64,
    /// Name the sender announced, when it announced one. Cosmetic.
    pub alias: Option<String>,
    /// Address the bytes are arriving from.
    ///
    /// Only the address, not the ephemeral source port: the port a sender's
    /// upload connection uses is not the one discovery advertises, and showing
    /// it would suggest a way back that does not exist.
    pub peer: IpAddr,
    /// What the receiver is doing.
    pub phase: Phase,
    /// Bytes written so far, across every item.
    pub sent: u64,
    /// Bytes the accepted items will hold when complete.
    pub total: u64,
    /// Items already verified and installed.
    pub files_done: usize,
    /// Items this session accepted.
    pub files_total: usize,
}

/// Where live receive progress is reported.
///
/// Called from the upload path, at most a few times a second, so a shell can
/// republish it as an ordinary progress event without the wire paying for a UI.
pub type ReceiveProgressSink = Arc<dyn Fn(ReceiveSnapshot) + Send + Sync>;

/// Where a receive that stopped before it finished is reported.
///
/// A receiver that is never told a sender went away draws a bar at the last
/// byte it saw, forever. The reason travels with the offer so a shell can end
/// the same row progress was filling.
pub type ReceiveFailureSink = Arc<dyn Fn(u64, String) + Send + Sync>;

/// How the server presents itself and where files land.
#[derive(Clone)]
pub struct ServerConfig {
    /// Name shown to other devices. Cosmetic and not trusted.
    pub alias: String,
    /// Device class shown in the peer list.
    pub device_type: DeviceType,
    /// Address to bind. Port 0 asks the OS for a free port, which the announce
    /// then carries.
    pub bind: SocketAddr,
    /// Directory that received files are written into.
    pub root: PathBuf,
    /// Capability tokens this build can actually serve.
    pub caps: Vec<String>,
    /// PIN required for first contact, if one is configured.
    ///
    /// `None` is an open receiver. `pin_required` in `/info` is derived from
    /// this, so the two can never disagree.
    pub pin: Option<String>,
    /// Consent policy, when the shell has one. `None` accepts every manifest,
    /// which is the CLI's and the test suite's behaviour.
    pub offer_gate: Option<OfferGate>,
    /// Where a fully verified transfer is reported. `None` is silent, which is
    /// the CLI's behaviour.
    pub receive_sink: Option<ReceiveSink>,
    /// Where a receive in progress is reported. `None` is silent.
    pub receive_progress: Option<ReceiveProgressSink>,
    /// Where a receive that stopped early is reported. `None` is silent.
    pub receive_failure: Option<ReceiveFailureSink>,
    /// How long a receive may stand still before it is reported as stopped.
    ///
    /// Shared with the sender through [`flit_api::STALL_TIMEOUT`] so both ends
    /// reach the same conclusion; configurable so a test can watch it happen
    /// without waiting out the real window.
    pub receive_stall: Duration,
}

impl Default for ServerConfig {
    fn default() -> Self {
        Self {
            alias: DEFAULT_ALIAS.to_string(),
            device_type: DeviceType::Desktop,
            bind: SocketAddr::from(([0, 0, 0, 0], TLS_PORT)),
            root: default_receive_dir(),
            caps: implemented_caps(),
            pin: None,
            offer_gate: None,
            receive_sink: None,
            receive_progress: None,
            receive_failure: None,
            receive_stall: flit_api::STALL_TIMEOUT,
        }
    }
}

impl std::fmt::Debug for ServerConfig {
    /// Never try to print a closure; say whether one is installed instead.
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        formatter
            .debug_struct("ServerConfig")
            .field("alias", &self.alias)
            .field("device_type", &self.device_type)
            .field("bind", &self.bind)
            .field("root", &self.root)
            .field("caps", &self.caps)
            .field("pin", &self.pin.as_ref().map(|_| "<set>"))
            .field("offer_gate", &self.offer_gate.is_some())
            .field("receive_sink", &self.receive_sink.is_some())
            .field("receive_progress", &self.receive_progress.is_some())
            .field("receive_failure", &self.receive_failure.is_some())
            .field("receive_stall", &self.receive_stall)
            .finish()
    }
}

impl ServerConfig {
    /// Set the display name.
    #[must_use]
    pub fn with_alias(mut self, alias: impl Into<String>) -> Self {
        self.alias = alias.into();
        self
    }

    /// Set the device class.
    #[must_use]
    pub fn with_device_type(mut self, device_type: DeviceType) -> Self {
        self.device_type = device_type;
        self
    }

    /// Bind somewhere else, e.g. loopback and an ephemeral port for tests.
    #[must_use]
    pub fn with_bind(mut self, bind: SocketAddr) -> Self {
        self.bind = bind;
        self
    }

    /// Choose the destination directory.
    #[must_use]
    pub fn with_root(mut self, root: impl Into<PathBuf>) -> Self {
        self.root = root.into();
        self
    }

    /// Require a PIN for first contact. See [`PinGuard`] for the format rules.
    #[must_use]
    pub fn with_pin(mut self, pin: impl Into<String>) -> Self {
        self.pin = Some(pin.into());
        self
    }

    /// Install the shell's consent policy for incoming offers.
    #[must_use]
    pub fn with_offer_gate(mut self, gate: OfferGate) -> Self {
        self.offer_gate = Some(gate);
        self
    }

    /// Install the shell's report for a finished receive.
    #[must_use]
    pub fn with_receive_sink(mut self, sink: ReceiveSink) -> Self {
        self.receive_sink = Some(sink);
        self
    }

    /// Install the shell's report for a receive that is still moving.
    #[must_use]
    pub fn with_receive_progress(mut self, sink: ReceiveProgressSink) -> Self {
        self.receive_progress = Some(sink);
        self
    }

    /// Install the shell's report for a receive that stopped before finishing.
    #[must_use]
    pub fn with_receive_failure(mut self, sink: ReceiveFailureSink) -> Self {
        self.receive_failure = Some(sink);
        self
    }

    /// Override how long a silent receive is left alone before it is reported.
    ///
    /// Only useful for tests; a shell should keep the shared
    /// [`flit_api::STALL_TIMEOUT`] so its two ends agree.
    #[must_use]
    pub fn with_receive_stall(mut self, window: Duration) -> Self {
        self.receive_stall = window;
        self
    }
}

/// Things that stop a server from starting.
#[derive(Debug, thiserror::Error)]
pub enum ServerError {
    /// The listening socket could not be created.
    #[error("could not bind {addr}: {source}")]
    Bind {
        /// The address that was refused.
        addr: SocketAddr,
        /// The operating system's reason.
        #[source]
        source: std::io::Error,
    },
    /// The destination directory could not be prepared.
    #[error("could not prepare {path}: {source}")]
    Root {
        /// The destination directory.
        path: PathBuf,
        /// The operating system's reason.
        #[source]
        source: std::io::Error,
    },
    /// The identity could not be turned into a certificate.
    #[error(transparent)]
    Tls(#[from] TlsError),
    /// rustls refused the certificate and key.
    #[error("TLS configuration was rejected: {0}")]
    TlsConfig(String),
    /// The configured PIN is not usable.
    #[error(transparent)]
    Pin(#[from] PinError),
    /// A socket operation failed after startup.
    #[error(transparent)]
    Io(#[from] std::io::Error),
}

/// A bound Flit receiver.
pub struct Server {
    listener: TcpListener,
    acceptor: TlsAcceptor,
    local_addr: SocketAddr,
    state: Arc<State>,
}

impl Server {
    /// Bind, build the TLS listener, and prepare the destination root.
    ///
    /// This does not start accepting connections; call [`Server::run`] or
    /// [`Server::run_until`].
    pub async fn bind(identity: &Identity, config: ServerConfig) -> Result<Self, ServerError> {
        // A PIN is validated before anything is bound or created, so a typo in
        // the configuration fails at startup instead of silently leaving the
        // receiver open.
        let pins = PinGuard::new(config.pin.clone())?;

        let listener =
            TcpListener::bind(config.bind)
                .await
                .map_err(|source| ServerError::Bind {
                    addr: config.bind,
                    source,
                })?;
        let local_addr = listener.local_addr()?;

        let sessions = Sessions::new(&config.root).map_err(|source| ServerError::Root {
            path: config.root.clone(),
            source,
        })?;

        let tls = identity.tls_identity(&subject_names(local_addr))?;
        let mut tls_config = rustls::ServerConfig::builder_with_provider(Arc::new(
            rustls::crypto::ring::default_provider(),
        ))
        .with_protocol_versions(&[&rustls::version::TLS13])
        .map_err(|e| ServerError::TlsConfig(e.to_string()))?
        // Client certificates are offered but never required: the `/info` probe
        // and a browser need to reach the port, while every Flit sender can now
        // prove an identity the receiver can bind trust to. The verifier accepts
        // any certificate because the identity is the key inside it, not a CA
        // chain; an unusable certificate simply yields no fingerprint.
        .with_client_cert_verifier(Arc::new(AcceptAnyClientCert))
        .with_single_cert(tls.cert_chain.clone(), tls.key)
        .map_err(|e| ServerError::TlsConfig(e.to_string()))?;
        tls_config.alpn_protocols = vec![b"flit/1".to_vec()];

        let info = Info {
            proto: PROTO_VERSION,
            alias: config.alias,
            device_id: identity.device_id(),
            fingerprint: identity.fingerprint(),
            device_type: config.device_type,
            port: local_addr.port(),
            version: env!("CARGO_PKG_VERSION").to_string(),
            caps: config.caps,
            pin_required: pins.required(),
        };

        Ok(Self {
            listener,
            acceptor: TlsAcceptor::from(Arc::new(tls_config)),
            local_addr,
            state: Arc::new(State {
                info,
                sessions,
                pins,
                offer_gate: config.offer_gate,
                receive_sink: config.receive_sink,
                receive_progress: config.receive_progress,
                receive_failure: config.receive_failure,
                receive_stall: config.receive_stall,
                last_receive_report: std::sync::Mutex::new(std::collections::HashMap::new()),
            }),
        })
    }

    /// The address actually bound, which is the authoritative one.
    #[must_use]
    pub fn local_addr(&self) -> SocketAddr {
        self.local_addr
    }

    /// What this server advertises to peers.
    #[must_use]
    pub fn info(&self) -> &Info {
        &self.state.info
    }

    /// The destination directory.
    #[must_use]
    pub fn root(&self) -> &std::path::Path {
        self.state.sessions.root()
    }

    /// Accept connections until the task is dropped.
    pub async fn run(self) -> std::io::Result<()> {
        self.run_until(std::future::pending()).await
    }

    /// Accept connections until `shutdown` resolves.
    pub async fn run_until<F>(self, shutdown: F) -> std::io::Result<()>
    where
        F: Future<Output = ()>,
    {
        tokio::pin!(shutdown);
        loop {
            tokio::select! {
                () = &mut shutdown => return Ok(()),
                accepted = self.listener.accept() => {
                    match accepted {
                        Ok((stream, peer)) => {
                            let acceptor = self.acceptor.clone();
                            let state = Arc::clone(&self.state);
                            tokio::spawn(async move {
                                handle_connection(stream, peer, acceptor, state).await;
                            });
                        }
                        // A single failed accept must not take the listener down.
                        Err(err) => {
                            log::warn!("accept failed: {err}");
                            tokio::time::sleep(Duration::from_millis(50)).await;
                        }
                    }
                }
            }
        }
    }
}

/// Complete one TLS handshake and serve HTTP/1.1 on it.
///
/// Handshake failures are expected: subnet scans, port probes and peers with a
/// different key all land here, and none of them are errors worth surfacing.
async fn handle_connection(
    stream: TcpStream,
    peer: SocketAddr,
    acceptor: TlsAcceptor,
    state: Arc<State>,
) {
    if let Err(err) = stream.set_nodelay(true) {
        log::debug!("could not disable Nagle for {peer}: {err}");
    }

    let tls = match acceptor.accept(stream).await {
        Ok(tls) => tls,
        Err(err) => {
            log::debug!("TLS handshake with {peer} failed: {err}");
            return;
        }
    };

    // The fingerprint is fixed for the life of the connection: it comes from
    // the certificate the client proved it holds during the handshake.
    let fingerprint = peer_fingerprint(&tls);
    let service = service_fn(move |request: Request<Incoming>| {
        let state = Arc::clone(&state);
        let fingerprint = fingerprint.clone();
        async move {
            Ok::<_, std::convert::Infallible>(
                http::route(request, state, peer.ip(), fingerprint).await,
            )
        }
    });

    if let Err(err) = hyper::server::conn::http1::Builder::new()
        .serve_connection(TokioIo::new(tls), service)
        .await
    {
        log::debug!("connection from {peer} ended: {err}");
    }
}

/// The identity a connection proved, if it presented a usable certificate.
///
/// A certificate that is not an Ed25519 identity yields `None` rather than an
/// error: the connection is still a valid probe or browser, it simply has no
/// fingerprint to bind consent to.
fn peer_fingerprint(tls: &tokio_rustls::server::TlsStream<TcpStream>) -> Option<String> {
    let (_, connection) = tls.get_ref();
    let certificate = connection.peer_certificates()?.first()?;
    let key = flit_crypto::ed25519_public_key(certificate.as_ref()).ok()?;
    Some(flit_crypto::fingerprint_of(&key))
}

/// Signature algorithms the ring provider can verify.
fn signature_algorithms() -> &'static WebPkiSupportedAlgorithms {
    static ALGORITHMS: OnceLock<WebPkiSupportedAlgorithms> = OnceLock::new();
    ALGORITHMS
        .get_or_init(|| rustls::crypto::ring::default_provider().signature_verification_algorithms)
}

/// Accepts any client certificate, because the certificate *is* the identity.
///
/// There is no CA to chain to: each device self-signs a certificate whose public
/// key is its Ed25519 identity. The receiver reads that key back out of the
/// certificate and binds consent to its fingerprint. The handshake signature is
/// still verified, so a client cannot present someone else's certificate without
/// holding the matching key.
#[derive(Debug)]
struct AcceptAnyClientCert;

impl ClientCertVerifier for AcceptAnyClientCert {
    fn offer_client_auth(&self) -> bool {
        true
    }

    fn client_auth_mandatory(&self) -> bool {
        false
    }

    fn root_hint_subjects(&self) -> &[DistinguishedName] {
        // No CA hints: an empty list means "offer a certificate if you have
        // one", which is exactly what any Flit sender does.
        &[]
    }

    fn verify_client_cert(
        &self,
        _end_entity: &CertificateDer<'_>,
        _intermediates: &[CertificateDer<'_>],
        _now: UnixTime,
    ) -> Result<ClientCertVerified, RustlsError> {
        Ok(ClientCertVerified::assertion())
    }

    fn verify_tls12_signature(
        &self,
        message: &[u8],
        cert: &CertificateDer<'_>,
        dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, RustlsError> {
        rustls::crypto::verify_tls12_signature(message, cert, dss, signature_algorithms())
    }

    fn verify_tls13_signature(
        &self,
        message: &[u8],
        cert: &CertificateDer<'_>,
        dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, RustlsError> {
        rustls::crypto::verify_tls13_signature(message, cert, dss, signature_algorithms())
    }

    fn supported_verify_schemes(&self) -> Vec<SignatureScheme> {
        signature_algorithms().supported_schemes()
    }
}

/// The default receive directory: a `Flit` folder inside the user's downloads.
#[must_use]
pub fn default_receive_dir() -> PathBuf {
    let home = if cfg!(windows) {
        std::env::var_os("USERPROFILE").map(PathBuf::from)
    } else {
        std::env::var_os("HOME").map(PathBuf::from)
    };
    home.unwrap_or_else(|| PathBuf::from("."))
        .join("Downloads")
        .join("Flit")
}

/// Names to put in the certificate's subject alternative names.
///
/// Pinning ignores these, but a certificate that names the addresses it is
/// reached on is easier to inspect when something goes wrong.
fn subject_names(local_addr: SocketAddr) -> Vec<String> {
    let mut names = vec!["localhost".to_string(), "127.0.0.1".to_string()];
    if local_addr.is_ipv6() {
        names.push("::1".to_string());
    }
    names.extend(local_ipv4_addrs().into_iter().map(|ip| ip.to_string()));
    names.sort();
    names.dedup();
    names
}

/// Best-effort list of this machine's LAN IPv4 addresses.
///
/// Uses the "connect a UDP socket and read back the chosen local address"
/// trick: no packets are sent, and a machine with no route simply gets an
/// empty list rather than an error.
#[must_use]
pub fn local_ipv4_addrs() -> Vec<Ipv4Addr> {
    let Ok(socket) = UdpSocket::bind("0.0.0.0:0") else {
        return Vec::new();
    };
    // TEST-NET-1 is never routed anywhere real; this only asks the kernel which
    // interface it would use for the default route.
    if socket.connect("192.0.2.1:9").is_err() {
        return Vec::new();
    }
    match socket.local_addr() {
        Ok(SocketAddr::V4(addr)) if !addr.ip().is_unspecified() => vec![*addr.ip()],
        _ => Vec::new(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn config_defaults_to_the_control_port() {
        let config = ServerConfig::default();
        assert_eq!(config.bind.port(), TLS_PORT);
        assert_eq!(config.alias, DEFAULT_ALIAS);
        assert!(config.caps.contains(&caps::RESUME.to_string()));
    }

    #[test]
    fn we_advertise_what_we_can_serve_and_nothing_else() {
        let caps = implemented_caps();
        assert!(caps.contains(&caps::PACK.to_string()));
        assert!(!caps.contains(&caps::PROGRESS_SSE.to_string()));
    }

    #[test]
    fn client_certificates_are_offered_but_not_required() {
        let verifier = AcceptAnyClientCert;
        assert!(verifier.offer_client_auth());
        assert!(!verifier.client_auth_mandatory());
        assert!(verifier.root_hint_subjects().is_empty());
    }

    #[test]
    fn subject_names_cover_loopback_and_are_deduplicated() {
        let names = subject_names(SocketAddr::from(([127, 0, 0, 1], 47821)));
        assert!(names.contains(&"localhost".to_string()));
        assert!(names.contains(&"127.0.0.1".to_string()));
        let mut sorted = names.clone();
        sorted.sort();
        sorted.dedup();
        assert_eq!(names, sorted);
    }
}
