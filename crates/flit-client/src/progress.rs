//! Live progress for a send, readable while it is still running.
//!
//! A receiver that is fast enough finishes before a UI could draw a bar, and a
//! slow one needs to show that something is happening. The sender updates
//! atomics as bytes leave and the UI reads them on its own schedule: no lock,
//! no channel, and a reader can never slow the transfer down.

use std::{
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, AtomicU8, AtomicU64, AtomicUsize, Ordering},
    },
    time::{Duration, Instant},
};

use flit_api::Phase;

/// The byte a [`Phase`] is stored as. `Phase` is a `flit-api` type, so the
/// mapping lives here rather than as an inherent method on a foreign enum.
const fn phase_byte(phase: Phase) -> u8 {
    match phase {
        Phase::Preparing => 0,
        Phase::Waiting => 1,
        Phase::Streaming => 2,
        Phase::Finishing => 3,
    }
}

/// Read a phase back. An unknown byte means a newer writer, which this reader
/// cannot understand; `Preparing` is the safe, honest default.
const fn phase_from_byte(byte: u8) -> Phase {
    match byte {
        1 => Phase::Waiting,
        2 => Phase::Streaming,
        3 => Phase::Finishing,
        _ => Phase::Preparing,
    }
}

/// How far along a send is. Cheap to clone; every clone reads the same counters.
#[derive(Debug, Clone, Default)]
pub struct SendProgress {
    inner: Arc<Counters>,
}

#[derive(Debug, Default)]
struct Counters {
    total_bytes: AtomicU64,
    sent_bytes: AtomicU64,
    total_files: AtomicUsize,
    files_done: AtomicUsize,
    cancelled: AtomicBool,
    phase: AtomicU8,
    /// When the receiver answered and bytes could move. `None` until then.
    streaming_at: Mutex<Option<Instant>>,
}

impl SendProgress {
    /// A fresh counter set, with no totals until the manifest exists.
    #[must_use]
    pub fn new() -> Self {
        Self::default()
    }

    /// Record what the whole send will cost, once every item is hashed.
    pub fn set_totals(&self, bytes: u64, files: usize) {
        self.inner.total_bytes.store(bytes, Ordering::Relaxed);
        self.inner.total_files.store(files, Ordering::Relaxed);
    }

    /// Total bytes the receiver is expected to hold when this finishes.
    #[must_use]
    pub fn total_bytes(&self) -> u64 {
        self.inner.total_bytes.load(Ordering::Relaxed)
    }

    /// Bytes already handed to the network, or already held by the receiver
    /// from an earlier attempt.
    #[must_use]
    pub fn sent_bytes(&self) -> u64 {
        self.inner.sent_bytes.load(Ordering::Relaxed)
    }

    /// How many files the send covers.
    #[must_use]
    pub fn total_files(&self) -> usize {
        self.inner.total_files.load(Ordering::Relaxed)
    }

    /// How many files have a final result.
    #[must_use]
    pub fn files_done(&self) -> usize {
        self.inner.files_done.load(Ordering::Relaxed)
    }

    /// `0.0..=1.0`. A send with nothing in it reports `1.0`, never `NaN`.
    #[must_use]
    pub fn fraction(&self) -> f32 {
        let total = self.total_bytes();
        if total == 0 {
            return 1.0;
        }
        (self.sent_bytes() as f32 / total as f32).clamp(0.0, 1.0)
    }

    /// Count bytes that left this machine, or that were already on the receiver.
    pub fn add_bytes(&self, bytes: u64) {
        self.inner.sent_bytes.fetch_add(bytes, Ordering::Relaxed);
    }

    /// Take bytes back when a resumed attempt turns out not to have kept them.
    ///
    /// Only the sender calls this, and only to make the count agree with what
    /// the receiver reports; it never goes below zero.
    pub(crate) fn subtract_bytes(&self, bytes: u64) {
        // A compare-exchange loop rather than `fetch_update`: the latter is
        // newer than this crate's MSRV.
        loop {
            let current = self.inner.sent_bytes.load(Ordering::Relaxed);
            let next = current.saturating_sub(bytes);
            if self
                .inner
                .sent_bytes
                .compare_exchange_weak(current, next, Ordering::Relaxed, Ordering::Relaxed)
                .is_ok()
            {
                return;
            }
        }
    }

    /// Count one file as finished, whether it succeeded or failed.
    pub fn item_done(&self) {
        self.inner.files_done.fetch_add(1, Ordering::Relaxed);
    }

    /// Say what the send is doing, so a UI does not have to infer it from a
    /// byte count that has not moved yet.
    pub fn set_phase(&self, phase: Phase) {
        self.inner.phase.store(phase_byte(phase), Ordering::Relaxed);
        // The receiver's answer is the moment the transfer itself begins.
        // Waiting for a person to decide is not part of it, so the clock
        // starts at the first phase that can only follow that answer.
        if matches!(phase, Phase::Streaming | Phase::Finishing) {
            let mut at = self
                .inner
                .streaming_at
                .lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner());
            if at.is_none() {
                *at = Some(Instant::now());
            }
        }
    }

    /// How long bytes have had to move, or `None` before the receiver answers.
    ///
    /// This is the number a finished send reports: the time the transfer took,
    /// not the time the person spent deciding whether to accept it. A send that
    /// never got past [`Phase::Waiting`] has no streaming window at all.
    #[must_use]
    pub fn streaming_for(&self) -> Option<Duration> {
        self.inner
            .streaming_at
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner())
            .map(|at| at.elapsed())
    }

    /// The phase last written by [`SendProgress::set_phase`].
    #[must_use]
    pub fn phase(&self) -> Phase {
        phase_from_byte(self.inner.phase.load(Ordering::Relaxed))
    }

    /// Ask the sender to stop.
    ///
    /// Cooperative by design: the next chunk boundary notices, the request is
    /// abandoned, and the sender tells the receiver to drop the session. That
    /// is the difference between a cancel and a kill.
    pub fn cancel(&self) {
        self.inner.cancelled.store(true, Ordering::Relaxed);
    }

    /// Whether [`SendProgress::cancel`] has been called.
    #[must_use]
    pub fn is_cancelled(&self) -> bool {
        self.inner.cancelled.load(Ordering::Relaxed)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_fresh_counter_reports_nothing_sent_and_nothing_to_send() {
        let progress = SendProgress::new();
        assert_eq!(progress.fraction(), 1.0, "an empty send is not NaN");
        assert_eq!(progress.files_done(), 0);
        assert!(!progress.is_cancelled());
    }

    #[test]
    fn counters_moved_by_one_clone_are_seen_by_another() {
        let writer = SendProgress::new();
        let reader = writer.clone();
        writer.set_totals(1000, 4);
        writer.add_bytes(250);
        writer.item_done();

        assert_eq!(reader.total_bytes(), 1000);
        assert_eq!(reader.sent_bytes(), 250);
        assert_eq!(reader.files_done(), 1);
        assert_eq!(reader.total_files(), 4);
        assert!((reader.fraction() - 0.25).abs() < f32::EPSILON);
    }

    #[test]
    fn more_bytes_than_declared_never_passes_one() {
        let progress = SendProgress::new();
        progress.set_totals(10, 1);
        progress.add_bytes(99);
        assert_eq!(progress.fraction(), 1.0);
    }

    #[test]
    fn cancel_is_visible_to_the_sender() {
        let progress = SendProgress::new();
        let sender = progress.clone();
        assert!(!sender.is_cancelled());
        progress.cancel();
        assert!(sender.is_cancelled());
    }

    #[test]
    fn a_fresh_send_is_preparing() {
        assert_eq!(SendProgress::new().phase(), Phase::Preparing);
    }

    #[test]
    fn the_phase_is_shared_by_every_clone() {
        let writer = SendProgress::new();
        let reader = writer.clone();
        writer.set_phase(Phase::Waiting);
        assert_eq!(reader.phase(), Phase::Waiting);
        writer.set_phase(Phase::Streaming);
        assert_eq!(reader.phase(), Phase::Streaming);
        writer.set_phase(Phase::Finishing);
        assert_eq!(reader.phase(), Phase::Finishing);
    }

    #[test]
    fn the_transfer_clock_starts_when_the_receiver_answers() {
        let progress = SendProgress::new();
        assert!(
            progress.streaming_for().is_none(),
            "nothing has been sent yet"
        );
        progress.set_phase(Phase::Preparing);
        assert!(
            progress.streaming_for().is_none(),
            "hashing is not the transfer"
        );
        progress.set_phase(Phase::Waiting);
        assert!(
            progress.streaming_for().is_none(),
            "a person deciding is not the transfer"
        );
        progress.set_phase(Phase::Streaming);
        assert!(
            progress.streaming_for().is_some(),
            "the answer starts the clock"
        );
    }

    #[test]
    fn the_transfer_clock_does_not_restart_on_a_later_phase() {
        let progress = SendProgress::new();
        progress.set_phase(Phase::Streaming);
        let first = progress.streaming_for().expect("streaming started");
        std::thread::sleep(Duration::from_millis(10));
        progress.set_phase(Phase::Finishing);
        let second = progress.streaming_for().expect("still streaming");
        assert!(
            second > first,
            "finishing continues the same window instead of restarting it"
        );
    }

    #[test]
    fn a_text_send_starts_its_clock_at_the_answer_too() {
        // Text never enters `Streaming`: the receiver answers and the send
        // goes straight to `Finishing`. The clock still starts at that answer.
        let progress = SendProgress::new();
        progress.set_phase(Phase::Waiting);
        assert!(progress.streaming_for().is_none());
        progress.set_phase(Phase::Finishing);
        assert!(progress.streaming_for().is_some());
    }
}
