# This is the source code of the exteraGram plugins SDK.
#
# We do not and cannot prevent the use of our code,
# but be respectful and credit the original author.
#
# Copyright @exteraGram, 2022-2026
#
# Licensed under the GNU GPL v. 3 or later, with the additional terms
# in ADDITIONAL_TERMS.md at the root of the repository.

from __future__ import annotations

import builtins
import os
import sys
import threading
import warnings
from typing import Any, Optional

from extera_utils.get_caller import plugin_id_from_meta

_TLGEN_PACKAGE = "org.telegram.tlgen"
_TGNET_PACKAGE = "org.telegram.tgnet"
_TL_ENUM_OBJECT_CLASS_NAME = "org.telegram.tgnet.TLEnumObject"
_PROXY_PREFIXES = frozenset(("org", "org.telegram"))
_SKIP_FILES = frozenset((
    "_tl_compat.py",
    "hook_utils.py",
    "base_plugin.py",
    "classes.py",
    "_importer.py",
    "get_caller.py",
))

_lock = threading.RLock()
_installed = False
_aliases_registered = False
_orig_import = None
_orig_jclass = None
_real_outers: dict[str, Any] = {}
_outer_proxies: dict[tuple[str, str], Any] = {}
_target_cache: dict[str, Any] = {}
_warned: set[tuple[str, str]] = set()
_deprecations: dict[str, dict[str, str]] = {}
_tl_enum_object_class = None

_OUTER_PACKAGES: dict[str, str] = {}
_ALIASES: dict[str, dict[str, str]] = {}
_EVENT_HOOK_ALIASES: dict[str, str] = {}
_OLD_TO_NEW_EVENT_HOOKS: dict[str, tuple[str, ...]] = {}
_OUTERS_BY_PACKAGE: dict[str, frozenset[str]] = {}
_FULL_OUTER_TO_SHORT: dict[str, str] = {}
_ENUM_CLASSES: frozenset[str] = frozenset()
_data_loaded = False


def _set_data(
    outer_packages: dict[str, str],
    aliases: dict[str, dict[str, str]],
    event_hook_aliases: dict[str, str],
) -> None:
    global _OUTER_PACKAGES, _ALIASES, _EVENT_HOOK_ALIASES, _OLD_TO_NEW_EVENT_HOOKS
    global _OUTERS_BY_PACKAGE, _FULL_OUTER_TO_SHORT, _ENUM_CLASSES, _data_loaded
    _OUTER_PACKAGES = outer_packages
    _ALIASES = aliases
    _EVENT_HOOK_ALIASES = event_hook_aliases
    old_to_new: dict[str, list[str]] = {}
    for new_name, old_name in event_hook_aliases.items():
        targets = old_to_new.setdefault(old_name, [])
        if new_name not in targets:
            targets.append(new_name)
    _OLD_TO_NEW_EVENT_HOOKS = {k: tuple(v) for k, v in old_to_new.items()}
    by_pkg: dict[str, set[str]] = {}
    full_to_short: dict[str, str] = {}
    for outer, pkg in outer_packages.items():
        by_pkg.setdefault(pkg, set()).add(outer)
        full_to_short[f"{pkg}.{outer}"] = outer
    _OUTERS_BY_PACKAGE = {pkg: frozenset(names) for pkg, names in by_pkg.items()}
    _FULL_OUTER_TO_SHORT = full_to_short
    _ENUM_CLASSES = frozenset(
        target.split(".", 1)[0]
        for outer_map in aliases.values()
        for target in outer_map.values()
        if "." in target and "<" not in target
    )
    _data_loaded = True


def _ensure_data() -> None:
    if _data_loaded:
        return
    with _lock:
        if _data_loaded:
            return
        try:
            from extera_utils import _tl_compat_data  # type: ignore
            _set_data(
                dict(_tl_compat_data.OUTER_PACKAGES),
                dict(_tl_compat_data.ALIASES),
                dict(_tl_compat_data.EVENT_HOOK_ALIASES),
            )
            return
        except Exception:
            pass
        _set_data({}, {}, {})


def _raw_jclass(name: str) -> Any:
    if _orig_jclass is not None:
        return _orig_jclass(name)
    import java  # type: ignore
    return java.jclass(name)


def _get_tl_enum_object_class() -> Any:
    global _tl_enum_object_class
    if _tl_enum_object_class is None:
        try:
            _tl_enum_object_class = _raw_jclass(_TL_ENUM_OBJECT_CLASS_NAME)
        except Exception:
            return None
    return _tl_enum_object_class


def _java_equals(a: Any, b: Any) -> bool:
    if a is b:
        return True
    try:
        return bool(a == b)
    except Exception:
        return False


def _plugin_id_from_globals(globals_dict: Any) -> str:
    if not isinstance(globals_dict, dict):
        return ""
    mod_name = globals_dict.get("__name__", "")
    filename = globals_dict.get("__file__", "")
    return plugin_id_from_meta(str(mod_name) if mod_name else "", str(filename) if filename else "") or ""


def _detect_caller_info(preferred_plugin_id: str = "") -> tuple[str, Optional[str]]:
    plugin_id = preferred_plugin_id
    location = None
    frame = None
    try:
        frame = sys._getframe(1)
        depth = 0
        while frame is not None and depth < 16:
            code = frame.f_code
            filename = code.co_filename or ""
            basename = os.path.basename(filename)
            if basename not in _SKIP_FILES and not filename.startswith("<frozen importlib"):
                if location is None:
                    location = f"{basename}:{code.co_name}:{frame.f_lineno}"
                if not plugin_id:
                    mod_name = frame.f_globals.get("__name__", "")
                    plugin_id = plugin_id_from_meta(str(mod_name) if mod_name else "", filename) or ""
                if plugin_id:
                    break
            frame = frame.f_back
            depth += 1
    except Exception:
        pass
    finally:
        del frame
    return plugin_id, location


def _format_replacement(target: str) -> str:
    if "<" in target:
        inner = target[target.index("<") + 1:target.rindex(">")]
        return f"{_TL_ENUM_OBJECT_CLASS_NAME} / {_TLGEN_PACKAGE}.{inner}"
    return f"{_TLGEN_PACKAGE}.{target}"


def _emit_deprecation(plugin_id: str, dedup_key: str, old_label: str, replacement: str, message: str) -> None:
    scope = plugin_id or "<unknown>"
    pair = (scope, dedup_key)
    with _lock:
        if pair in _warned:
            return
        _warned.add(pair)
        _deprecations.setdefault(scope, {})[old_label] = replacement

    try:
        import log_utils  # type: ignore
        if plugin_id:
            logger = log_utils._plugin_logger(plugin_id)
            log_utils._write_logcat(log_utils.LogLevel.WARNING, logger.tag, message)
            logger._dispatch(log_utils.LogLevel.WARNING, message, None, None)
        else:
            log_utils._write_logcat(log_utils.LogLevel.WARNING, "tl_compat", message)
        return
    except Exception:
        pass

    try:
        log_cls = _raw_jclass("android.util.Log")
        tag = f"plugin.{plugin_id}" if plugin_id else "tl_compat"
        log_cls.w(tag, message)
        return
    except Exception:
        pass

    try:
        warnings.warn(message, DeprecationWarning, stacklevel=3)
    except Exception:
        pass


def _warn_deprecated_class(old_name: str, target: str, preferred_plugin_id: str = "") -> None:
    plugin_id, location = _detect_caller_info(preferred_plugin_id)
    replacement = _format_replacement(target)
    prefix = f"[{location}] " if location else ""
    extra = ""
    if target.startswith("TLGen_Bool."):
        extra = f" (check with {replacement}.is(res))"
    message = (
        f"{prefix}Deprecated TL class '{old_name}' -> use '{replacement}'{extra}; "
        f"compatibility shim will be removed in a future update"
    )
    _emit_deprecation(plugin_id, f"cls:{old_name}", old_name, replacement, message)


def warn_deprecated_event_hook(plugin_id: Optional[str], hook_name: str, match_substring: bool = False) -> None:
    if not hook_name or not isinstance(hook_name, str):
        return
    _ensure_data()
    if _installed:
        _ensure_event_hook_aliases_registered()
    pid = plugin_id or ""
    if not match_substring:
        targets = _OLD_TO_NEW_EVENT_HOOKS.get(hook_name)
        if not targets:
            return
        replacement = " / ".join(targets)
        _, location = _detect_caller_info(pid)
        prefix = f"[{location}] " if location else ""
        message = (
            f"{prefix}Deprecated event hook '{hook_name}' -> use '{replacement}'; "
            f"compatibility shim will be removed in a future update"
        )
        _emit_deprecation(pid, f"hook:{hook_name}", f"hook:{hook_name}", replacement, message)
        return

    if hook_name.startswith(("TLMethod_", "TLGen_")):
        return
    matches_legacy = any(hook_name in old_name for old_name in _OLD_TO_NEW_EVENT_HOOKS)
    if not matches_legacy:
        return
    matches_new = any(hook_name in new_name for new_name in _EVENT_HOOK_ALIASES)
    if matches_new:
        return
    replacement = "TLMethod_* / TLGen_Update_* / TLGen_Updates_*"
    _, location = _detect_caller_info(pid)
    prefix = f"[{location}] " if location else ""
    message = (
        f"{prefix}Deprecated event hook substring '{hook_name}' only matches legacy TL names -> "
        f"migrate to '{replacement}'; compatibility shim will be removed in a future update"
    )
    _emit_deprecation(pid, f"hook_sub:{hook_name}", f"hook_substring:{hook_name}", replacement, message)


def get_deprecations(plugin_id: Optional[str] = None) -> dict[str, list[tuple[str, str]]]:
    with _lock:
        if plugin_id is not None:
            entries = _deprecations.get(plugin_id, {})
            return {plugin_id: sorted(entries.items())} if entries else {}
        return {pid: sorted(entries.items()) for pid, entries in sorted(_deprecations.items())}


def clear_plugin(plugin_id: Optional[str]) -> None:
    if not plugin_id:
        return
    with _lock:
        for key in [k for k in _outer_proxies if k[1] == plugin_id]:
            _outer_proxies.pop(key, None)
        for pair in [p for p in _warned if p[0] == plugin_id]:
            _warned.discard(pair)
        _deprecations.pop(plugin_id, None)


class _TLEnumConstantMeta(type):
    _enum_cls_name: str
    _const_name: str
    _boxed_response: bool
    _const_cached: Any

    def _get_constant(cls) -> Any:
        if cls._const_cached is None:
            enum_cls = _raw_jclass(f"{_TLGEN_PACKAGE}.{cls._enum_cls_name}")
            cls._const_cached = getattr(enum_cls, cls._const_name)
        return cls._const_cached

    def __instancecheck__(cls, instance: Any) -> bool:
        if instance is None:
            return False
        try:
            const = cls._get_constant()
        except Exception:
            return False
        if _java_equals(instance, const):
            return True
        enum_obj_cls = _get_tl_enum_object_class()
        if enum_obj_cls is not None:
            try:
                if isinstance(instance, enum_obj_cls):
                    return _java_equals(instance.value, const)
            except Exception:
                return False
        return False

    def __subclasscheck__(cls, subclass: Any) -> bool:
        if not isinstance(subclass, type):
            raise TypeError("issubclass() arg 1 must be a class")
        return subclass is cls

    def __call__(cls, *args: Any, **kwargs: Any) -> Any:
        const = cls._get_constant()
        if cls._boxed_response:
            enum_obj_cls = _get_tl_enum_object_class()
            if enum_obj_cls is not None:
                return enum_obj_cls(const)
        return const

    def getClass(cls) -> Any:
        if cls._boxed_response:
            enum_obj_cls = _get_tl_enum_object_class()
            if enum_obj_cls is not None:
                return enum_obj_cls.getClass()
        return _raw_jclass(f"{_TLGEN_PACKAGE}.{cls._enum_cls_name}").getClass()

    def __getattr__(cls, name: str) -> Any:
        if name.startswith("__") and name.endswith("__"):
            raise AttributeError(name)
        const = cls._get_constant()
        if name == "constructor":
            try:
                field = const.getClass().getDeclaredField("constructor")
                field.setAccessible(True)
                return field.getInt(const)
            except Exception:
                pass
        return getattr(const, name)


class _TLEnumBoxMeta(type):
    _inner_cls_name: str
    _boxed_response: bool
    _inner_cls_cached: Any

    def _get_inner_class(cls) -> Any:
        if cls._inner_cls_cached is None:
            cls._inner_cls_cached = _raw_jclass(f"{_TLGEN_PACKAGE}.{cls._inner_cls_name}")
        return cls._inner_cls_cached

    def __instancecheck__(cls, instance: Any) -> bool:
        if instance is None:
            return False
        try:
            inner_cls = cls._get_inner_class()
        except Exception:
            return False
        try:
            if isinstance(instance, inner_cls):
                return True
        except Exception:
            pass
        if cls._boxed_response:
            enum_obj_cls = _get_tl_enum_object_class()
            if enum_obj_cls is not None:
                try:
                    if isinstance(instance, enum_obj_cls):
                        return isinstance(instance.value, inner_cls)
                except Exception:
                    return False
        return False

    def __subclasscheck__(cls, subclass: Any) -> bool:
        if not isinstance(subclass, type):
            raise TypeError("issubclass() arg 1 must be a class")
        if subclass is cls:
            return True
        if isinstance(subclass, _TLEnumConstantMeta):
            return subclass._enum_cls_name == cls._inner_cls_name
        try:
            inner_cls = cls._get_inner_class()
            return issubclass(subclass, inner_cls)
        except Exception:
            return False

    def __call__(cls, *args: Any, **kwargs: Any) -> Any:
        raise TypeError(f"Cannot instantiate abstract TL type {cls.__name__}")

    def getClass(cls) -> Any:
        if cls._boxed_response:
            enum_obj_cls = _get_tl_enum_object_class()
            if enum_obj_cls is not None:
                return enum_obj_cls.getClass()
        return cls._get_inner_class().getClass()

    def __getattr__(cls, name: str) -> Any:
        if name.startswith("__") and name.endswith("__"):
            raise AttributeError(name)
        inner_cls = cls._get_inner_class()
        if cls._boxed_response and name == "TLdeserialize":
            def _deserialize(stream: Any, constructor: int, exception: bool) -> Any:
                value = inner_cls.TLdeserialize(stream, constructor, exception)
                if value is None:
                    return None
                enum_obj_cls = _get_tl_enum_object_class()
                return enum_obj_cls(value) if enum_obj_cls is not None else value
            return _deserialize
        return getattr(inner_cls, name)


def _resolve_target(old_display_name: str, target: str) -> Any:
    cached = _target_cache.get(target)
    if cached is not None:
        return cached
    with _lock:
        cached = _target_cache.get(target)
        if cached is not None:
            return cached
        if "<" in target:
            inner_name = target[target.index("<") + 1:target.rindex(">")]
            resolved: Any = _TLEnumBoxMeta(
                old_display_name,
                (),
                {"_inner_cls_name": inner_name, "_boxed_response": True, "_inner_cls_cached": None},
            )
        elif "." in target:
            enum_cls_name, const_name = target.split(".", 1)
            resolved = _TLEnumConstantMeta(
                old_display_name,
                (),
                {
                    "_enum_cls_name": enum_cls_name,
                    "_const_name": const_name,
                    "_boxed_response": enum_cls_name == "TLGen_Bool",
                    "_const_cached": None,
                },
            )
        elif target in _ENUM_CLASSES:
            resolved = _TLEnumBoxMeta(
                old_display_name,
                (),
                {"_inner_cls_name": target, "_boxed_response": False, "_inner_cls_cached": None},
            )
        else:
            resolved = _raw_jclass(f"{_TLGEN_PACKAGE}.{target}")
        _target_cache[target] = resolved
        return resolved


class _TLOuterProxy:
    def __init__(
        self,
        outer_name: str,
        full_name: str,
        real_class: Any,
        aliases: dict[str, str],
        plugin_id: str = "",
    ):
        object.__setattr__(self, "_outer_name", outer_name)
        object.__setattr__(self, "_full_name", full_name)
        object.__setattr__(self, "_real", real_class)
        object.__setattr__(self, "_aliases", aliases)
        object.__setattr__(self, "_plugin_id", plugin_id)

    def __getattr__(self, name: str) -> Any:
        real = object.__getattribute__(self, "_real")
        if real is not None:
            try:
                val = getattr(real, name)
            except AttributeError:
                pass
            else:
                if isinstance(val, type) and not name.startswith("_"):
                    object.__setattr__(self, name, val)
                return val
        aliases = object.__getattribute__(self, "_aliases")
        target = aliases.get(name)
        if target is None:
            outer_name = object.__getattribute__(self, "_outer_name")
            raise AttributeError(f"type object '{outer_name}' has no attribute '{name}'")
        outer_name = object.__getattribute__(self, "_outer_name")
        old_display = f"{outer_name}.{name}"
        try:
            resolved = _resolve_target(old_display, target)
        except Exception as exc:
            raise AttributeError(f"type object '{outer_name}' has no attribute '{name}'") from exc
        plugin_id = object.__getattribute__(self, "_plugin_id")
        _warn_deprecated_class(old_display, target, plugin_id)
        if plugin_id and not name.startswith("_"):
            object.__setattr__(self, name, resolved)
        return resolved

    def getClass(self) -> Any:
        real = object.__getattribute__(self, "_real")
        if real is not None:
            return real.getClass()
        raise AttributeError(f"'{object.__getattribute__(self, '_full_name')}' has no Java outer class")

    def __dir__(self) -> list[str]:
        names = set(object.__getattribute__(self, "_aliases").keys())
        real = object.__getattribute__(self, "_real")
        if real is not None:
            names.update(dir(real))
        return sorted(names)

    def __repr__(self) -> str:
        real = object.__getattribute__(self, "_real")
        if real is not None:
            return repr(real)
        return f"<TLCompatProxy '{object.__getattribute__(self, '_full_name')}'>"


def _get_real_outer(outer_name: str, full_name: str) -> Any:
    if outer_name in _real_outers:
        return _real_outers[outer_name]
    try:
        real_class = _raw_jclass(full_name)
    except Exception:
        real_class = None
    _real_outers[outer_name] = real_class
    return real_class


def _get_outer_proxy(outer_name: str, plugin_id: str = "") -> _TLOuterProxy:
    key = (outer_name, plugin_id)
    proxy = _outer_proxies.get(key)
    if proxy is not None:
        return proxy
    with _lock:
        proxy = _outer_proxies.get(key)
        if proxy is not None:
            return proxy
        _ensure_data()
        pkg = _OUTER_PACKAGES[outer_name]
        full_name = f"{pkg}.{outer_name}"
        real_class = _get_real_outer(outer_name, full_name)
        proxy = _TLOuterProxy(outer_name, full_name, real_class, _ALIASES.get(outer_name, {}), plugin_id)
        _outer_proxies[key] = proxy
        return proxy


def _fallback_import(orig: Any, name: str, globals: Any, locals: Any, fromlist: Any, level: int) -> Any:
    if orig is not None:
        return orig(name, globals, locals, fromlist, level)
    current = builtins.__import__
    if current is _compat_import:
        raise ImportError(name)
    return current(name, globals, locals, fromlist, level)


class _TLPackageProxy:
    def __init__(self, pkg_name: str, orig_import: Any, globals_dict: Any, locals_dict: Any, plugin_id: str):
        self._pkg_name = pkg_name
        self._orig_import = orig_import
        self._globals = globals_dict
        self._locals = locals_dict
        self._plugin_id = plugin_id
        self._aliased_outers = _OUTERS_BY_PACKAGE.get(pkg_name, frozenset())

    def __getattr__(self, name: str) -> Any:
        if name in self._aliased_outers:
            return _get_outer_proxy(name, self._plugin_id)
        sub_pkg = f"{self._pkg_name}.{name}"
        if sub_pkg in _OUTERS_BY_PACKAGE or sub_pkg in _PROXY_PREFIXES:
            return _TLPackageProxy(sub_pkg, self._orig_import, self._globals, self._locals, self._plugin_id)
        try:
            mod = _fallback_import(self._orig_import, self._pkg_name, self._globals, self._locals, (name,), 0)
            return getattr(mod, name)
        except (ImportError, AttributeError) as exc:
            raise AttributeError(name) from exc


def _split_old_class_name(normalized: str) -> Optional[tuple[str, Optional[str]]]:
    if normalized in _FULL_OUTER_TO_SHORT:
        return _FULL_OUTER_TO_SHORT[normalized], None
    for full_outer, short_outer in _FULL_OUTER_TO_SHORT.items():
        if normalized.startswith(full_outer):
            rest = normalized[len(full_outer):]
            if len(rest) > 1 and rest[0] in ("$", "."):
                return short_outer, rest[1:]
    return None


def resolve_class_name(name: str, *, warn: bool = False) -> str:
    if not isinstance(name, str) or "tgnet" not in name:
        return name
    _ensure_data()
    if not _FULL_OUTER_TO_SHORT:
        return name

    if name.startswith("["):
        dims = 0
        while dims < len(name) and name[dims] == "[":
            dims += 1
        body = name[dims:]
        if body.startswith("L") and body.endswith(";"):
            inner_raw = body[1:-1]
            use_slashes = "/" in inner_raw
            resolved = resolve_class_name(inner_raw.replace("/", "."), warn=warn)
            if resolved != inner_raw.replace("/", "."):
                formatted = resolved.replace(".", "/") if use_slashes else resolved
                return ("[" * dims) + "L" + formatted + ";"
        return name

    use_slashes = "/" in name
    normalized = name.replace("/", ".")
    split = _split_old_class_name(normalized)
    if split is None:
        return name
    outer, inner = split
    if inner is None:
        return name
    target = _ALIASES.get(outer, {}).get(inner)
    if target is None:
        return name
    if warn:
        _warn_deprecated_class(f"{outer}.{inner}", target)
    if "<" in target:
        resolved_fqn = _TL_ENUM_OBJECT_CLASS_NAME
    elif "." in target:
        enum_cls_name = target.split(".", 1)[0]
        resolved_fqn = _TL_ENUM_OBJECT_CLASS_NAME if enum_cls_name == "TLGen_Bool" else f"{_TLGEN_PACKAGE}.{enum_cls_name}"
    else:
        resolved_fqn = f"{_TLGEN_PACKAGE}.{target}"
    return resolved_fqn.replace(".", "/") if use_slashes else resolved_fqn


def resolve_java_class(obj: Any) -> Optional[Any]:
    if isinstance(obj, (_TLOuterProxy, _TLEnumConstantMeta, _TLEnumBoxMeta)):
        try:
            return obj.getClass()
        except Exception:
            return None
    return None


def _compat_jclass(clsname: Any) -> Any:
    if not isinstance(clsname, str) or "tgnet" not in clsname:
        return _raw_jclass(clsname)
    _ensure_data()
    if clsname.startswith("["):
        return _raw_jclass(resolve_class_name(clsname, warn=True))
    normalized = clsname.replace("/", ".")
    split = _split_old_class_name(normalized)
    if split is None:
        return _raw_jclass(clsname)
    outer, inner = split
    if inner is None:
        plugin_id, _ = _detect_caller_info()
        return _get_outer_proxy(outer, plugin_id)
    target = _ALIASES.get(outer, {}).get(inner)
    if target is None:
        return _raw_jclass(clsname)
    old_display = f"{outer}.{inner}"
    resolved = _resolve_target(old_display, target)
    _warn_deprecated_class(old_display, target)
    return resolved


def _compat_import(name: str, globals: Any = None, locals: Any = None, fromlist: Any = (), level: int = 0) -> Any:
    orig = _orig_import
    if level == 0 and isinstance(name, str) and name.startswith(_TGNET_PACKAGE):
        _ensure_data()
        if fromlist:
            if name in _OUTERS_BY_PACKAGE:
                outers = _OUTERS_BY_PACKAGE[name]
                if any(item in outers or f"{name}.{item}" in _OUTERS_BY_PACKAGE for item in fromlist):
                    plugin_id = _plugin_id_from_globals(globals)
                    return _TLPackageProxy(name, orig, globals, locals, plugin_id)
            elif name in _FULL_OUTER_TO_SHORT:
                plugin_id = _plugin_id_from_globals(globals)
                return _get_outer_proxy(_FULL_OUTER_TO_SHORT[name], plugin_id)
        elif name in _OUTERS_BY_PACKAGE or name in _FULL_OUTER_TO_SHORT:
            plugin_id = _plugin_id_from_globals(globals)
            return _TLPackageProxy("org", orig, globals, locals, plugin_id)
    return _fallback_import(orig, name, globals, locals, fromlist, level)


def _ensure_event_hook_aliases_registered() -> None:
    global _aliases_registered
    if _aliases_registered:
        return
    with _lock:
        if _aliases_registered:
            return
        _ensure_data()
        if not _EVENT_HOOK_ALIASES:
            _aliases_registered = True
            return
        try:
            controller_cls = _raw_jclass("com.exteragram.messenger.plugins.PluginsController")
            controller = controller_cls.getInstance()
            setter = getattr(controller, "setEventHookAliases", None)
            if setter is None:
                return
            encoded = "\n".join(
                f"{new_name}\t{old_name}"
                for new_name, old_name in _EVENT_HOOK_ALIASES.items()
            )
            setter(encoded)
            _aliases_registered = True
        except Exception:
            pass


def _clear_event_hook_aliases() -> None:
    global _aliases_registered
    if not _aliases_registered:
        return
    try:
        controller_cls = _raw_jclass("com.exteragram.messenger.plugins.PluginsController")
        controller = controller_cls.getInstance()
        clearer = getattr(controller, "clearEventHookAliases", None)
        if clearer is not None:
            clearer()
    except Exception:
        pass
    finally:
        _aliases_registered = False


def install() -> None:
    global _installed, _orig_import, _orig_jclass, _aliases_registered
    with _lock:
        if _installed:
            return
        _orig_import = builtins.__import__
        builtins.__import__ = _compat_import
        try:
            import java  # type: ignore
            _orig_jclass = java.jclass
            java.jclass = _compat_jclass
        except Exception:
            _orig_jclass = None
        _aliases_registered = False
        _installed = True


def uninstall() -> None:
    global _installed, _orig_import, _orig_jclass, _tl_enum_object_class
    with _lock:
        if not _installed:
            return
        _clear_event_hook_aliases()
        if _orig_import is not None and builtins.__import__ is _compat_import:
            builtins.__import__ = _orig_import
        try:
            import java  # type: ignore
            if _orig_jclass is not None and java.jclass is _compat_jclass:
                java.jclass = _orig_jclass
        except Exception:
            pass
        _orig_import = None
        _orig_jclass = None
        _tl_enum_object_class = None
        _real_outers.clear()
        _outer_proxies.clear()
        _target_cache.clear()
        _warned.clear()
        _deprecations.clear()
        _installed = False
