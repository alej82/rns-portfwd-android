"""JSON bridge between the native Android UI and the Python engine."""

import json
import threading

from . import bootstrap, validation
from .engine import Engine, EngineError
from .profiles import ProfileStore
from .validation import ValidationError

_LOCK = threading.RLock()
_ENGINE = None
_PROFILES = None
_CONFIGURED = False


def _dumps(value):
    return json.dumps(value, default=str, separators=(",", ":"))


def _error(code, field=None, message=None, **params):
    return {
        "code": str(code),
        "field": field,
        "message": message,
        "params": params,
    }


def _ok(**fields):
    result = {"ok": True}
    result.update(fields)
    return _dumps(result)


def _fail(error):
    return _dumps({"ok": False, "error": error})


def _ensure():
    if _ENGINE is None or _PROFILES is None:
        raise RuntimeError("bridge is not initialised")


def init(home):
    """Configure paths and create the engine/profile store once."""
    global _ENGINE, _PROFILES, _CONFIGURED
    with _LOCK:
        if not _CONFIGURED:
            bootstrap.configure(str(home), android=True)
            _PROFILES = ProfileStore()
            _ENGINE = Engine()
            _CONFIGURED = True
        return _ok()


def start_engine():
    with _LOCK:
        _ensure()
        try:
            _ENGINE.start()
            return _ok()
        except EngineError as error:
            return _fail(_error(error.code, error.field, str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def poll():
    with _LOCK:
        _ensure()
        snapshot = _ENGINE.snapshot()
        events = _ENGINE.drain_events()
        return _dumps({"snapshot": snapshot, "events": events})


def profiles():
    with _LOCK:
        _ensure()
        try:
            return _ok(profiles=_PROFILES.ordered())
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def validate_config(server_hash, forwards_json, list_password):
    with _LOCK:
        try:
            forwards = json.loads(forwards_json or "[]")
            resolved_hash, resolved_forwards, resolved_list = validation.validate_config(
                server_hash, forwards, list_password
            )
            return _ok(
                hash=resolved_hash,
                forwards=resolved_forwards,
                list_password=resolved_list,
            )
        except ValidationError as error:
            return _fail(_error(error.code, getattr(error, "field", None), str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def validate_stamp_config(mode, cost):
    with _LOCK:
        try:
            resolved_mode, resolved_cost = validation.validate_stamp_config(mode, cost)
            return _ok(mode=resolved_mode, cost=resolved_cost)
        except ValidationError as error:
            return _fail(_error(error.code, getattr(error, "field", None), str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def validate_forward(name, port, protocol, public, password, forwards_json, index):
    with _LOCK:
        try:
            existing = json.loads(forwards_json or "[]")
            resolved = {
                "name": validation.validate_name(name),
                "local_port": validation.validate_port(port),
                "protocol": validation.validate_protocol(protocol),
                "password": None if public else validation.validate_password(password),
            }
            try:
                index_value = int(index)
            except (TypeError, ValueError):
                index_value = -1
            for position, forward in enumerate(existing):
                if position == index_value or resolved["local_port"] == 0:
                    continue
                if (
                    forward.get("local_port") == resolved["local_port"]
                    and (forward.get("protocol") or "tcp") == resolved["protocol"]
                ):
                    return _fail(_error("config", "duplicate", "duplicate forward"))
            return _ok(forward=resolved)
        except ValidationError as error:
            return _fail(_error(error.code, getattr(error, "field", None), str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def save_profile(
    server_hash,
    label,
    forwards_json,
    list_password,
    identify,
    stamp_mode,
    stamp_cost,
):
    with _LOCK:
        _ensure()
        try:
            forwards = json.loads(forwards_json or "[]")
            resolved_hash, resolved_forwards, resolved_list = validation.validate_config(
                server_hash, forwards, list_password
            )
            resolved_mode, resolved_cost = validation.validate_stamp_config(
                stamp_mode, stamp_cost
            )
            entry = _PROFILES.upsert(
                resolved_hash,
                label,
                resolved_forwards,
                resolved_list,
                identify=bool(identify),
                stamp_mode=resolved_mode,
                stamp_cost=resolved_cost,
            )
            return _ok(profile=entry, profiles=_PROFILES.ordered())
        except ValidationError as error:
            return _fail(_error(error.code, getattr(error, "field", None), str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def delete_profile(profile_id):
    with _LOCK:
        _ensure()
        try:
            _PROFILES.delete(str(profile_id))
            return _ok(profiles=_PROFILES.ordered())
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def identity_hash():
    with _LOCK:
        _ensure()
        try:
            value = _ENGINE.identity_hash()
            if not value:
                return _fail(_error("identity_error", None, "identity unavailable"))
            return _ok(hash=str(value))
        except EngineError as error:
            return _fail(_error(error.code, error.field, str(error)))
        except Exception as error:
            return _fail(_error("identity_error", None, f"{type(error).__name__}: {error}"))


def connect(
    server_hash,
    forwards_json,
    list_password,
    identify,
    stamp_mode,
    stamp_cost,
):
    with _LOCK:
        _ensure()
        try:
            forwards = json.loads(forwards_json or "[]")
            _ENGINE.connect(
                server_hash,
                forwards,
                list_password,
                identify=bool(identify),
                stamp_mode=stamp_mode,
                stamp_cost=stamp_cost,
            )
            return _ok()
        except EngineError as error:
            return _fail(_error(error.code, error.field, str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def stop():
    with _LOCK:
        _ensure()
        try:
            _ENGINE.stop()
            return _ok()
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def list_services(server_hash, list_password, stamp_mode, stamp_cost):
    with _LOCK:
        _ensure()
        try:
            _ENGINE.list_services(
                server_hash,
                list_password,
                stamp_mode=stamp_mode,
                stamp_cost=stamp_cost,
            )
            return _ok()
        except EngineError as error:
            return _fail(_error(error.code, error.field, str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))


def probe(
    server_hash,
    service,
    password,
    identify,
    stamp_mode,
    stamp_cost,
):
    with _LOCK:
        _ensure()
        try:
            _ENGINE.probe(
                server_hash,
                service,
                password,
                identify=bool(identify),
                stamp_mode=stamp_mode,
                stamp_cost=stamp_cost,
            )
            return _ok()
        except EngineError as error:
            return _fail(_error(error.code, error.field, str(error)))
        except Exception as error:
            return _fail(_error("internal", None, f"{type(error).__name__}: {error}"))
