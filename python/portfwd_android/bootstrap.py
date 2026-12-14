"""Android/Chaquopy environment setup run before constructing the engine."""

import os
import signal

from .paths import prepare_environment


def apply_signal_patch():
    """Allow RNS to register signal handlers from a worker thread.

    ``RNS.Reticulum.__init__`` registers SIGINT/SIGTERM handlers near the end
    of construction. On Chaquopy all Python calls run on a worker thread, where
    ``signal.signal`` raises ``ValueError``. Android owns process signals via
    the foreground service, so dropping the off-thread registration preserves
    the rest of Reticulum initialisation. Idempotent.
    """
    if getattr(signal, "_portfwd_android_patched", False):
        return
    real_signal = signal.signal

    def safe_signal(sig, handler):
        try:
            return real_signal(sig, handler)
        except ValueError:
            return None

    signal.signal = safe_signal
    signal._portfwd_android_patched = True


def configure(home, android=True):
    """Point the engine at the app private home and apply Android patches."""
    os.environ["PORTFWD_HOME"] = str(home)
    if android:
        os.environ["PORTFWD_ANDROID"] = "1"
        os.environ.setdefault("ANDROID_ARGUMENT", str(home))
    else:
        os.environ.pop("PORTFWD_ANDROID", None)
    prepare_environment()
    if android:
        apply_signal_patch()
    return os.environ["PORTFWD_HOME"]
