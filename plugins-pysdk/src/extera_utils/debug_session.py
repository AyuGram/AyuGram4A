# This is the source code of the exteraGram plugins SDK.
#
# We do not and cannot prevent the use of our code,
# but be respectful and credit the original author.
#
# Copyright @exteraGram, 2022-2026
#
# Licensed under the GNU GPL v. 3 or later, with the additional terms
# in ADDITIONAL_TERMS.md at the root of the repository.

import ast
import fnmatch
import io
import itertools
import json
import threading
import traceback
from typing import Any, Callable, Dict, List, Optional

MAX_HANDLES = 32
MAX_HOOKS = 16
MAX_MEMBERS = 300
MAX_STRING = 20000
MAX_OUTPUT = 100000
MAX_ITEMS = 24
QUEUES = {
    "stage": "stageQueue",
    "global": "globalQueue",
    "search": "searchQueue",
    "plugins": "pluginsQueue",
}


class DebugError(Exception):
    pass


def _is_java(value: Any) -> bool:
    try:
        from java.lang import Object
        return isinstance(value, Object)
    except Exception:
        return False


def _clip(text: str, limit: int) -> str:
    return text if len(text) <= limit else f"{text[:limit]}…({len(text)})"


def describe(value: Any, depth: int = 1) -> Any:
    if value is None or isinstance(value, (bool, int, float)):
        return value
    if isinstance(value, str):
        return _clip(value, MAX_STRING)
    if _is_java(value):
        try:
            from com.exteragram.messenger.plugins.debug import ValueDescriber
            return json.loads(str(ValueDescriber.describeJson(value, depth)))["v"]
        except Exception:
            return {"@": type(value).__name__, "repr": _clip(str(value), 400)}
    if isinstance(value, dict):
        entries = {
            _clip(str(key), 400): describe(item, depth - 1)
            for key, item in itertools.islice(value.items(), MAX_ITEMS)
        }
        return {"@": type(value).__name__, "size": len(value), "entries": entries}
    if isinstance(value, (list, tuple, set, frozenset)):
        items = [describe(item, depth - 1) for item in itertools.islice(value, MAX_ITEMS)]
        return {"@": type(value).__name__, "size": len(value), "items": items}
    return {"@": type(value).__qualname__, "repr": _clip(repr(value), 400)}


def _is_pattern(name: Any) -> bool:
    return isinstance(name, str) and name != "<init>" and any(char in name for char in "*?[")


def _vm_debug_method(name: str) -> Any:
    from java import jclass

    try:
        bypass = jclass("org.lsposed.hiddenapibypass.HiddenApiBypass")
        vm_debug = jclass("java.lang.Class").forName("dalvik.system.VMDebug")
        for method in bypass.getDeclaredMethods(vm_debug).toArray():
            if method.getName() == name:
                method.setAccessible(True)
                return method
    except Exception as e:
        raise DebugError(f"VMDebug.{name} is unavailable: {str(e).splitlines()[0]}")
    raise DebugError(f"this Android version has no VMDebug.{name}")


def _resolve_class(target: Any) -> Any:
    from hook_utils import java_class

    resolved = java_class(target)
    if resolved is None:
        raise DebugError(f"class '{target}' not found")
    return resolved


def count_instances(target: Any, subclasses: bool = False) -> int:
    from java import jboolean

    return int(_vm_debug_method("countInstancesOfClass").invoke(None, _resolve_class(target), jboolean(subclasses)))


def instances(target: Any, subclasses: bool = False) -> List[Any]:
    from java import jarray, jboolean, jclass

    classes = jarray(jclass("java.lang.Class"))([_resolve_class(target)])
    return list(_vm_debug_method("getInstancesOfClasses").invoke(None, classes, jboolean(subclasses))[0])


def split_code(code: str):
    tree = ast.parse(code, "<debug>", "exec")
    expression = None
    if tree.body and isinstance(tree.body[-1], ast.Expr):
        expression = compile(ast.Expression(tree.body.pop().value), "<debug>", "eval")
    return compile(tree, "<debug>", "exec"), expression


class _Hook:
    def __init__(self, hook_id: str, spec: Dict[str, Any], trace: Any, members: List[str]):
        self.id = hook_id
        self.spec = spec
        self.trace = trace
        self.members = members
        self.unhooks: List[Any] = []

    def remove(self):
        self.trace.close()
        unhooks, self.unhooks = self.unhooks, []
        for unhook in unhooks:
            try:
                unhook.unhook()
            except Exception:
                pass

    def info(self) -> Dict[str, Any]:
        reason = self.trace.getFinishReason()
        info = {
            "id": self.id,
            "class": self.spec.get("class"),
            "method": self.spec.get("method"),
            "members": self.members[:MAX_ITEMS],
            "member_count": len(self.members),
            "hits": self.trace.hits(),
            "skipped": self.trace.skipped(),
            "active": reason is None,
            "finished": reason,
        }
        if self.spec.get("site"):
            info["site"] = self.spec["site"]
        if self.spec.get("stats"):
            info["stats"] = json.loads(str(self.trace.statsJson()))
        return info


class DebugSession:
    _instance: Optional["DebugSession"] = None
    _instance_lock = threading.Lock()

    def __init__(self):
        self.namespace: Dict[str, Any] = {}
        self.hooks: Dict[str, _Hook] = {}
        self._handles = itertools.count(1)
        self._hook_ids = itertools.count(1)
        self._cursor = 0
        self._lock = threading.RLock()
        self._reset_namespace()

    @classmethod
    def get(cls) -> "DebugSession":
        with cls._instance_lock:
            if cls._instance is None:
                cls._instance = DebugSession()
            return cls._instance

    @classmethod
    def close(cls):
        with cls._instance_lock:
            session, cls._instance = cls._instance, None
        if session is not None:
            session.remove_hooks(None)

    def _reset_namespace(self):
        namespace: Dict[str, Any] = {
            "__name__": "__debug__", "dump": describe, "session": self,
            "instances": instances, "count_instances": count_instances,
        }
        try:
            import client_utils
            import hook_utils
            import java

            namespace.update({
                name: getattr(java, name)
                for name in ("jclass", "jarray", "jboolean", "jint", "jlong", "jfloat", "jdouble")
            })
            namespace.update(
                find_class=hook_utils.find_class,
                java_class=hook_utils.java_class,
                get_private_field=hook_utils.get_private_field,
                set_private_field=hook_utils.set_private_field,
                get_static_private_field=hook_utils.get_static_private_field,
                fragment=client_utils.get_last_fragment,
                account=client_utils.get_selected_account,
                messages_controller=client_utils.get_messages_controller,
                messages_storage=client_utils.get_messages_storage,
                user_config=client_utils.get_user_config,
            )
        except Exception:
            namespace["__helpers_error__"] = traceback.format_exc()
        self.namespace = namespace
        self._handles = itertools.count(1)

    def evaluate(self, code: str, thread: str = "ui", timeout: float = 10, depth: int = 1) -> Dict[str, Any]:
        try:
            body, expression = split_code(code)
        except SyntaxError:
            return {"error": traceback.format_exc(limit=0)}

        output = io.StringIO()
        result: Dict[str, Any] = {}
        done = threading.Event()
        namespace = self.namespace

        def emit(*args, **kwargs):
            kwargs["file"] = output
            print(*args, **kwargs)

        def run():
            try:
                namespace["print"] = emit
                exec(body, namespace)
                if expression is not None:
                    value = eval(expression, namespace)
                    result["value"] = describe(value, depth)
                    if value is not None:
                        result["handle"] = self._keep(value)
            except BaseException as e:
                result["error"] = "".join(traceback.format_exception(type(e), e, e.__traceback__.tb_next))
            finally:
                done.set()

        self._dispatch(run, thread)
        if not done.wait(timeout):
            return {
                "error": f"timed out after {timeout}s on '{thread}'; the code may still be running",
                "stack": self._thread_stack(thread),
                "output": _clip(output.getvalue(), MAX_OUTPUT),
            }
        text = output.getvalue()
        if text:
            result["output"] = _clip(text, MAX_OUTPUT)
        return result

    def _keep(self, value: Any) -> str:
        index = next(self._handles)
        name = f"_{index}"
        self.namespace[name] = value
        self.namespace["_"] = value
        self.namespace.pop(f"_{index - MAX_HANDLES}", None)
        return name

    def _dispatch(self, run: Callable[[], None], thread: str):
        if thread == "server":
            run()
        elif thread == "ui":
            from android_utils import run_on_ui_thread
            run_on_ui_thread(run)
        elif thread == "storage":
            from android_utils import R
            from client_utils import get_messages_storage
            get_messages_storage().getStorageQueue().postRunnable(R(run))
        elif thread in QUEUES:
            from android_utils import R
            from org.telegram.messenger import Utilities
            getattr(Utilities, QUEUES[thread]).postRunnable(R(run))
        else:
            names = ", ".join(["ui", "server", "storage", *QUEUES])
            raise DebugError(f"unknown thread '{thread}', expected one of: {names}")

    @staticmethod
    def _thread_stack(thread: str) -> List[str]:
        if thread != "ui":
            return []
        try:
            from android.os import Looper
            return [str(frame) for frame in Looper.getMainLooper().getThread().getStackTrace()][:40]
        except Exception:
            return []

    def add_hook(self, spec: Dict[str, Any]) -> Dict[str, Any]:
        with self._lock:
            self._sweep()
            active = [hook for hook in self.hooks.values() if hook.unhooks]
            if len(active) >= MAX_HOOKS:
                raise DebugError(f"{MAX_HOOKS} hooks are already active, remove some first")

            wildcard = _is_pattern(spec.get("method"))
            site = spec.get("site")
            members = self._resolve_members(spec, constructors=bool(site))
            if not site and len(members) > MAX_MEMBERS:
                raise DebugError(
                    f"'{spec.get('method')}' matches {len(members)} methods, the limit is {MAX_MEMBERS}; narrow the pattern"
                )
            hook_id = f"h{next(self._hook_ids)}"
            if site:
                trace, install = self._site_installer(hook_id, spec, site)
            else:
                trace, install = self._method_installer(hook_id, spec)

            hook = _Hook(hook_id, spec, trace, [])
            failures: List[str] = []
            try:
                for member in members:
                    try:
                        hook.unhooks.extend(install(member))
                        hook.members.append(str(member))
                    except Exception as e:
                        if not wildcard:
                            raise
                        failures.append(str(e).splitlines()[0])
            except BaseException as e:
                hook.remove()
                raise DebugError(str(e).splitlines()[0])
            if not hook.unhooks:
                hook.remove()
                reason = failures[0] if failures else "nothing matched"
                raise DebugError(f"nothing was hooked ({len(members)} members tried): {reason}")
            self.hooks[hook_id] = hook
            return hook.info()

    def _method_installer(self, hook_id: str, spec: Dict[str, Any]):
        from com.exteragram.messenger.plugins.debug import TraceHook
        from de.robv.android.xposed import XposedBridge

        try:
            condition = self._callback(spec.get("condition"), "eval")
            before = self._callback(spec.get("before"), "exec")
            after = self._callback(spec.get("after"), "exec")
        except SyntaxError as e:
            raise DebugError(f"hook code does not compile: {e}")
        config = {
            "args": bool(spec.get("args", True)),
            "result": bool(spec.get("result", True)),
            "stack": int(spec.get("stack", 0)),
            "capture": [str(path) for path in spec.get("capture") or []],
            "watch": [str(path) for path in spec.get("watch") or []],
            "depth": int(spec.get("depth", 0)),
            "limit": int(spec.get("limit", 20)),
            "interval_ms": int(spec.get("interval_ms", 0)),
            "ttl_ms": int(float(spec.get("ttl", 600)) * 1000),
            "stats": bool(spec.get("stats", False)),
        }
        trace = self._create_trace(TraceHook, [hook_id, json.dumps(config), condition, before, after])
        return trace, lambda member: [XposedBridge.hookMethod(member, trace)]

    def _site_installer(self, hook_id: str, spec: Dict[str, Any], site: Dict[str, Any]):
        from com.exteragram.hook import ExteraHook, HookTarget, InstructionMatcher
        from com.exteragram.messenger.plugins.debug import TraceSite

        kind = site.get("kind")
        occurrence = int(site.get("occurrence", -1))
        if kind in ("write", "read"):
            field = self._resolve_field(site.get("target") or "")
            factory = HookTarget.fieldWrite if kind == "write" else HookTarget.fieldRead
            targets = lambda member: [factory(member, field, occurrence)]
        elif kind == "call":
            class_name, _, method_name = (site.get("target") or "").rpartition(".")
            callees = self._resolve_members({"class": class_name, "method": method_name, "params": site.get("params")})
            targets = lambda member: [HookTarget.callSite(member, callee, occurrence) for callee in callees]
        elif kind == "return":
            targets = lambda member: [HookTarget.instruction(member, InstructionMatcher.returnValue(occurrence))]
        else:
            raise DebugError(f"unknown site kind '{kind}', expected write, read, call or return")

        config = {
            "kind": kind,
            "stack": int(spec.get("stack", 0)),
            "depth": int(spec.get("depth", 0)),
            "limit": int(spec.get("limit", 20)),
            "ttl_ms": int(float(spec.get("ttl", 600)) * 1000),
            "changed_only": bool(site.get("changed_only", False)),
        }
        trace = self._create_trace(TraceSite, [hook_id, json.dumps(config)])

        def install(member):
            handles = []
            error = None
            for target in targets(member):
                try:
                    handles.append(ExteraHook.hook(target).intercept(trace))
                except Exception as e:
                    error = e
            if not handles and error is not None:
                raise error
            return handles

        return trace, install

    @staticmethod
    def _resolve_field(target: str) -> Any:
        from hook_utils import java_class

        class_name, _, field_name = target.rpartition(".")
        owner = java_class(class_name) if class_name else None
        if owner is None:
            raise DebugError(f"class '{class_name}' not found; a field is written as package.Class.field")
        current = owner
        while current is not None:
            for field in current.getDeclaredFields():
                if field.getName() == field_name:
                    return field
            current = current.getSuperclass()
        raise DebugError(f"field '{field_name}' not found in {class_name} or its superclasses")

    @staticmethod
    def _create_trace(trace_class: Any, arguments: List[Any]) -> Any:
        try:
            return trace_class(*arguments)
        except Exception as e:
            raise DebugError(str(e).splitlines()[0])

    def _callback(self, code: Optional[str], mode: str) -> Optional[Callable[[Any], Any]]:
        if not code:
            return None
        compiled = compile(code, "<debug-hook>", mode)
        namespace = self.namespace

        def call(param):
            scope = {"param": param, "this": param.thisObject, "args": param.args}
            value = eval(compiled, namespace, scope)
            return bool(value) if mode == "eval" else None

        return call

    @staticmethod
    def _resolve_members(spec: Dict[str, Any], constructors: bool = False) -> List[Any]:
        from hook_utils import java_class
        from java.lang.reflect import Modifier

        class_name = spec.get("class")
        method_name = spec.get("method")
        if not class_name or not method_name:
            raise DebugError("class and method are required")
        owner = java_class(class_name)
        if owner is None:
            raise DebugError(f"class '{class_name}' not found; nested classes use Outer$Inner")

        params = spec.get("params")
        wanted = None
        if params is not None:
            wanted = []
            for name in params:
                param_class = java_class(name)
                if param_class is None:
                    raise DebugError(f"parameter type '{name}' not found")
                wanted.append(param_class.getName())

        def matches(member) -> bool:
            if wanted is None:
                return True
            return [param.getName() for param in member.getParameterTypes()] == wanted

        def concrete(member) -> bool:
            modifiers = member.getModifiers()
            return not Modifier.isAbstract(modifiers) and not Modifier.isNative(modifiers)

        if method_name == "<init>":
            members = [member for member in owner.getDeclaredConstructors() if matches(member)]
            if not members:
                raise DebugError(f"no matching constructor in {class_name}")
            return members

        if _is_pattern(method_name):
            members = [
                member for member in owner.getDeclaredMethods()
                if fnmatch.fnmatchcase(member.getName(), method_name) and concrete(member) and matches(member)
            ]
            if constructors and method_name == "*":
                members.extend(owner.getDeclaredConstructors())
            if not members:
                raise DebugError(f"no method of {class_name} matches '{method_name}'")
            return members

        current = owner
        while current is not None:
            members = [
                member for member in current.getDeclaredMethods()
                if member.getName() == method_name and concrete(member) and matches(member)
            ]
            if members:
                return members
            current = current.getSuperclass()
        raise DebugError(f"no matching non-abstract method '{method_name}' in {class_name} or its superclasses")

    def remove_hooks(self, hook_id: Optional[str]) -> Dict[str, Any]:
        with self._lock:
            if hook_id in (None, "all"):
                removed = list(self.hooks)
            elif hook_id in self.hooks:
                removed = [hook_id]
            else:
                raise DebugError(f"hook '{hook_id}' not found")
            for key in removed:
                self.hooks.pop(key).remove()
            return {"removed": removed}

    def list_hooks(self) -> Dict[str, Any]:
        with self._lock:
            self._sweep()
            return {"hooks": [hook.info() for hook in self.hooks.values()]}

    def _sweep(self):
        for hook in self.hooks.values():
            if hook.unhooks and hook.trace.getFinishReason() is not None:
                hook.remove()

    def events(self, since: Optional[int], wait: float, limit: int) -> Dict[str, Any]:
        from com.exteragram.messenger.plugins.debug import TraceBuffer

        start = self._cursor if since is None else int(since)
        page = json.loads(str(TraceBuffer.poll(start, int(wait * 1000), limit)))
        if since is None:
            self._cursor = page["next"]
        with self._lock:
            self._sweep()
            page["active_hooks"] = [hook.id for hook in self.hooks.values() if hook.unhooks]
        return page

    def reset(self) -> Dict[str, Any]:
        from com.exteragram.messenger.plugins.debug import TraceBuffer

        removed = self.remove_hooks(None)
        TraceBuffer.clear()
        self._cursor = int(TraceBuffer.sequence())
        self._reset_namespace()
        return removed


def handle(action: str, command: Dict[str, Any]) -> Dict[str, Any]:
    try:
        session = DebugSession.get()
        if action == "debug_eval":
            return session.evaluate(
                command.get("code") or "",
                command.get("thread") or "ui",
                float(command.get("timeout", 10)),
                int(command.get("depth", 1)),
            )
        if action == "debug_hook":
            return session.add_hook(command)
        if action == "debug_unhook":
            return session.remove_hooks(command.get("hook_id"))
        if action == "debug_hooks":
            return session.list_hooks()
        if action == "debug_events":
            return session.events(
                command.get("since"),
                float(command.get("wait", 0)),
                int(command.get("limit", 50)),
            )
        if action == "debug_reset":
            return session.reset()
        if action == "debug_run":
            from extera_utils import debug_console
            return debug_console.run(command.get("argv"))
        return {"error": f"unknown debug action '{action}'"}
    except DebugError as e:
        return {"error": str(e)}
    except BaseException:
        return {"error": traceback.format_exc()}
