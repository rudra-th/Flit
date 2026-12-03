//! A peer that stops reading must be reported, not waited on for an hour.
//!
//! The real receiver reads everything it is given, so the only way to exercise
//! the idle watchdog is a peer that completes the handshake, answers the
//! manifest, and then goes silent while the body is still arriving.

use std::{
    sync::Arc,
    time::{Duration, SystemTime, UNIX_EPOCH},
};

use flit_client::{Client, ClientError};
use flit_crypto::Identity;
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::TcpListener,
};
use tokio_rustls::TlsAcceptor;

/// A directory that does not need a temp-dir crate.
fn scratch(name: &str) -> std::path::PathBuf {
    let unique = format!(
        "flit-stall-{}-{}-{name}",
        std::process::id(),
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos()
    );
    let path = std::env::temp_dir().join(unique);
    std::fs::create_dir_all(&path).unwrap();
    path
}

/// Answer the manifest, then never read another byte.
///
/// The upload body fills the socket and stops being polled, which is exactly
/// the shape of a laptop that closed its lid mid-send.
async fn silent_after_prepare(identity: &Identity) -> std::net::SocketAddr {
    let listener = TcpListener::bind(("127.0.0.1", 0)).await.unwrap();
    let addr = listener.local_addr().unwrap();

    let tls = identity.tls_identity(&["localhost".to_string()]).unwrap();
    let mut config = rustls::ServerConfig::builder_with_provider(Arc::new(
        rustls::crypto::ring::default_provider(),
    ))
    .with_protocol_versions(&[&rustls::version::TLS13])
    .unwrap()
    .with_no_client_auth()
    .with_single_cert(tls.cert_chain, tls.key)
    .unwrap();
    config.alpn_protocols = vec![b"flit/1".to_vec()];
    let acceptor = TlsAcceptor::from(Arc::new(config));

    tokio::spawn(async move {
        let (stream, _) = listener.accept().await.unwrap();
        let mut tls = acceptor.accept(stream).await.unwrap();

        // Read the prepare request head. The manifest body may still be in
        // flight; the response does not depend on it.
        let mut buf = Vec::new();
        let mut chunk = [0u8; 4096];
        while !buf.windows(4).any(|window| window == b"\r\n\r\n") {
            match tls.read(&mut chunk).await {
                Ok(0) | Err(_) => return,
                Ok(read) => buf.extend_from_slice(&chunk[..read]),
            }
        }

        let body = br#"{"session_id":"s1","accepted":["i1"],"rejected":[],"offset":0}"#;
        let head = format!(
            "HTTP/1.1 201 Created\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n",
            body.len()
        );
        tls.write_all(head.as_bytes()).await.unwrap();
        tls.write_all(body).await.unwrap();
        tls.flush().await.unwrap();

        // From here on the peer is gone: no reads, no response, no close.
        tokio::time::sleep(Duration::from_secs(60)).await;
    });

    addr
}

#[tokio::test]
async fn a_peer_that_stops_reading_is_reported_as_stalled() {
    let identity = Identity::from_secret_bytes([41u8; 32]);
    let addr = silent_after_prepare(&identity).await;

    let client = Client::new(addr, &identity.fingerprint())
        .unwrap()
        // Short enough for a test, long enough to survive the poll interval.
        .with_stall_timeout(Duration::from_millis(250))
        .with_transfer_timeout(Duration::from_secs(30));
    let mut connection = client.connect().await.expect("connect");

    let dir = scratch("big");
    let source = dir.join("big.bin");
    // Large enough that the body cannot disappear into socket buffers: the
    // watchdog must see the count stop, not simply finish.
    std::fs::write(&source, vec![0u8; 8 * 1024 * 1024]).unwrap();

    let started = std::time::Instant::now();
    let error = connection.send_file(&source, None).await.unwrap_err();
    connection.close();

    assert!(
        matches!(error, ClientError::Stalled { .. }),
        "expected a stall, got {error}"
    );
    assert!(
        started.elapsed() < Duration::from_secs(10),
        "the watchdog waited far longer than its window: {:?}",
        started.elapsed()
    );

    std::fs::remove_dir_all(&dir).ok();
}
