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

import argparse
import json
import re
import shlex
import textwrap
from typing import Any, Callable, Dict, List, Optional, Tuple

FIND_MARKER = "@@find "
EVAL_VALUE_FLAGS = ("--thread", "--timeout", "--depth")
NARROW_WIDTH = 44
PYTHON_AFTER_NAME = re.compile(r"\s*([-+*/%&|^]?=|[.,:\[(])")

SNIPPETS = {
    "fragments": (
        "ui",
        """
_layout = fragment().getParentLayout()
for _i, _f in enumerate(_layout.getFragmentStack().toArray()):
    print(_i, _f.getClass().getName())
""",
    ),
    "views": (
        "ui",
        """
def _snip_views(view, indent, budget):
    if budget[0] <= 0:
        return
    budget[0] -= 1
    vis = {0: "", 4: " INVISIBLE", 8: " GONE"}.get(view.getVisibility(), "")
    line = "%s%s [%d,%d %dx%d]%s" % (
        "  " * indent, view.getClass().getName(), view.getLeft(), view.getTop(),
        view.getWidth(), view.getHeight(), vis,
    )
    if view.getAlpha() != 1:
        line += " alpha=%.2f" % view.getAlpha()
    if view.getTranslationX() or view.getTranslationY():
        line += " tr=%.1f,%.1f" % (view.getTranslationX(), view.getTranslationY())
    if hasattr(view, "getText"):
        line += " text=%r" % str(view.getText())[:60]
    print(line)
    if hasattr(view, "getChildCount"):
        for i in range(view.getChildCount()):
            _snip_views(view.getChildAt(i), indent + 1, budget)

for _root in jclass("org.telegram.messenger.AndroidUtilities").allGlobalViews().toArray():
    _snip_views(_root, 0, [600])
""",
    ),
    "threads": (
        "server",
        """
_traces = jclass("java.lang.Thread").getAllStackTraces()
for _thread in _traces.keySet().toArray():
    _frames = _traces.get(_thread)
    print("%s (%s)" % (_thread.getName(), _thread.getState()))
    for _frame in list(_frames)[:14]:
        print("    " + str(_frame))
""",
    ),
}

FIND_CODE = """
import json as _json

def _snip_label(view, deep):
    parts = []
    if hasattr(view, "getText"):
        try:
            parts.append(str(view.getText()))
        except Exception:
            pass
    description = view.getContentDescription()
    if description is not None:
        parts.append(str(description))
    if deep and not parts:
        try:
            info = view.createAccessibilityNodeInfo()
            for value in (info.getText(), info.getContentDescription()):
                if value is not None:
                    parts.append(str(value))
        except Exception:
            pass
    return " | ".join(part for part in parts if part)

def _snip_find(text, name):
    rect_class = jclass("android.graphics.Rect")
    found = []

    def walk(view, origin):
        if view.getVisibility() != 0 or view.getAlpha() == 0:
            return
        rect = rect_class()
        if view.getWidth() > 0 and view.getHeight() > 0 and view.getGlobalVisibleRect(rect):
            class_name = view.getClass().getName()
            label = _snip_label(view, text is not None)
            if (name is None or name in class_name.lower()) and (text is None or text in label.lower()):
                found.append({
                    "class": class_name, "text": label[:80],
                    "x": rect.left + origin[0], "y": rect.top + origin[1],
                    "w": rect.width(), "h": rect.height(),
                    "cx": rect.centerX() + origin[0], "cy": rect.centerY() + origin[1],
                })
        if hasattr(view, "getChildCount"):
            for index in range(view.getChildCount()):
                walk(view.getChildAt(index), origin)

    for root in jclass("org.telegram.messenger.AndroidUtilities").allGlobalViews().toArray():
        location = jarray(jint)([0, 0])
        root.getLocationOnScreen(location)
        walk(root, (location[0], location[1]))
    if text is not None:
        found.sort(key=lambda item: item["w"] * item["h"])
    return found

print(%r + _json.dumps(_snip_find(%r, %r)[:%d]))
"""

OPEN_CODE = """
_target = %r
if _target.lstrip("-").isdigit():
    _dialog = int(_target)
    _bundle = jclass("android.os.Bundle")()
    if _dialog > 0:
        _bundle.putLong("user_id", _dialog)
    else:
        _bundle.putLong("chat_id", -_dialog)
    fragment().presentFragment(jclass("org.telegram.ui.ChatActivity")(_bundle))
elif "://" in _target or _target.startswith("t.me/"):
    jclass("org.telegram.messenger.browser.Browser").openUrl(fragment().getParentActivity(), _target)
else:
    fragment().presentFragment(jclass(_target)())
print("top fragment:", fragment().getClass().getName())
"""

INSTANCES_CODE = """
if %r:
    jclass("java.lang.System").gc()
    jclass("java.lang.System").runFinalization()
    jclass("java.lang.System").gc()
_name, _subclasses = %r, %r
print(count_instances(_name, _subclasses), "instances")
try:
    _found = instances(_name, _subclasses)
except Exception as _error:
    _found = None
    print("the objects themselves are not available:", str(_error).splitlines()[0])
_found
"""

PROFILE_CODE = """
import threading as _threading, time as _time

class _Profile:
    thread = None
    stop = True
    raw = []
    stacks = None
    started = 0.0
    elapsed = 0.0

def _profile_start(interval_ms):
    if not _Profile.stop:
        raise RuntimeError("the profiler is already running")
    main = jclass("android.os.Looper").getMainLooper().getThread()
    raw = _Profile.raw = []
    _Profile.stacks = None
    _Profile.stop = False
    def run():
        delay = interval_ms / 1000.0
        deadline = _time.perf_counter() + 120
        while not _Profile.stop and _time.perf_counter() < deadline:
            raw.append(main.getStackTrace())
            _time.sleep(delay)
        _Profile.stop = True
        _Profile.elapsed = _time.perf_counter() - _Profile.started
    _Profile.started = _time.perf_counter()
    _Profile.thread = _threading.Thread(target=run, daemon=True)
    _Profile.thread.start()

def _profile_stacks():
    if _Profile.stacks is None:
        skip = ("LSPHooker_", "com.exteragram.hook.", "de.robv.android.xposed.", "a.")
        stacks = []
        for sample in _Profile.raw:
            names = []
            for frame in sample:
                cls = frame.getClassName()
                if cls.startswith(skip):
                    continue
                names.append(cls[cls.rfind(".") + 1:] + "." + frame.getMethodName())
            if names and names[0] != "MessageQueue.nativePollOnce":
                names.reverse()
                stacks.append(names)
        _Profile.stacks = stacks
    return _Profile.stacks

def _profile_stop():
    _Profile.stop = True
    if _Profile.thread is not None:
        _Profile.thread.join(5)
    total = len(_Profile.raw)
    busy = len(_profile_stacks())
    period = _Profile.elapsed * 1000.0 / max(1, total)
    print("%d samples in %.1f s, one per %.2f ms; main thread busy in %d (%.0f ms)" % (
        total, _Profile.elapsed, period, busy, busy * period))

def _profile_report(target, depth, min_share, self_time):
    stacks = _profile_stacks()
    period = _Profile.elapsed * 1000.0 / max(1, len(_Profile.raw))
    tree = {}
    leaves = {}
    matched = 0
    for names in stacks:
        start = 0
        if target:
            start = -1
            for index, name in enumerate(names):
                if target in name:
                    start = index + 1
                    break
            if start < 0:
                continue
        matched += 1
        leaves[names[-1]] = leaves.get(names[-1], 0) + 1
        node = tree
        for name in names[start:start + depth]:
            entry = node.setdefault(name, [0, {}])
            entry[0] += 1
            node = entry[1]
    print("%d samples (%.0f ms) %s" % (matched, matched * period, ("inside " + target) if target else "of main-thread work"))
    if self_time:
        for name, count in sorted(leaves.items(), key=lambda item: -item[1])[:30]:
            print("%5.1f%% %6.0f ms  %s" % (100.0 * count / max(1, matched), count * period, name))
        return
    def show(node, indent):
        for name, (count, children) in sorted(node.items(), key=lambda item: -item[1][0]):
            if count < matched * min_share:
                continue
            print("%s%5.1f%% %6.0f ms  %s" % ("  " * indent, 100.0 * count / max(1, matched), count * period, name))
            show(children, indent + 1)
    show(tree, 0)
"""

LOG_LINE = re.compile(r"^\s*(\d+)\.(\d+)\s+\d+\s+\d+\s+([VDIWEF])\s+(.*?)\s*: (.*)$")
LOG_LEVELS = "VDIWEF"
LOG_NOISE = re.compile(
    r"DevServer\]|^\[log\] (Client connection closed|Accepted connection from uid|Received command:|Sent response for)"
)


class ConsoleError(Exception):
    pass


class ConsoleExit(Exception):
    pass


class _Parser(argparse.ArgumentParser):
    def error(self, message):
        raise ConsoleError(f"{self.format_usage()}{self.prog}: {message}")

    def _print_message(self, message, file=None):
        raise ConsoleExit(message or "")

    def exit(self, status=0, message=None):
        raise ConsoleExit(message or "")

    def _get_formatter(self):
        if getattr(self, "narrow", False):
            return self.formatter_class(prog=self.prog, width=NARROW_WIDTH, max_help_position=4)
        return super()._get_formatter()


def build_parser(prog: str = "extera_debug", description: Optional[str] = None, narrow: bool = False) -> argparse.ArgumentParser:
    parser = _Parser(prog=prog, description=description, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)

    commands.add_parser("ping", help="check that the dev server answers")

    evaluate_command = commands.add_parser("eval", help="run Python inside the app; the last expression is returned")
    evaluate_command.add_argument("code", nargs="?", help="code, or - for stdin")
    evaluate_command.add_argument("-f", "--file", help="read the code from a file")
    evaluate_command.add_argument("--thread", default="ui", help="ui (default), server, storage, stage, global, search, plugins")
    evaluate_command.add_argument("--timeout", type=float, default=10)
    evaluate_command.add_argument("--depth", type=int, default=1, help="field depth for the returned Java object (0-4)")

    hook = commands.add_parser("hook", help="trace calls of a Java method, or a place inside it")
    hook.add_argument("target", help="Class.method; Outer$Inner.method; Class.<init>; Class.* or Class.on* for many methods")
    hook.add_argument("--params", help="comma-separated parameter types to pick one overload; omit to hook all")
    hook.add_argument("--capture", action="append", default=[], help="value path read on entry: this.field, arg0.field.method(), after:this.field, result.field")
    hook.add_argument("--watch", action="append", default=[], help="value path (this… or argN…); record the call only when the value differs between entry and exit")
    hook.add_argument("--stats", action="store_true", help="record no events, only call counts and durations per method (see hooks)")
    hook.add_argument("--site", help="trace a place inside the method instead of the method: write:Class.field, read:Class.field, call:Class.method, return")
    hook.add_argument("--site-params", help="parameter types of the callee for call: sites")
    hook.add_argument("--occurrence", type=int, default=-1, help="which occurrence of the site in the bytecode, 0-based; -1 for all")
    hook.add_argument("--no-args", action="store_true")
    hook.add_argument("--no-result", action="store_true")
    hook.add_argument("--stack", type=int, default=0, help="caller stack frames to record")
    hook.add_argument("--depth", type=int, default=0, help="field depth for args, result and captures (0-4)")
    hook.add_argument("--limit", type=int, default=20, help="stop after this many recorded calls")
    hook.add_argument("--ttl", type=float, default=600, help="stop after this many seconds")
    hook.add_argument("--interval", type=int, default=0, help="record at most one call per this many ms")
    hook.add_argument("--if", dest="condition", help="Python expression over param, this, args; record only when true")
    hook.add_argument("--before", help="Python code run on entry (param, this, args)")
    hook.add_argument("--after", help="Python code run on exit (param, this, args)")

    watch = commands.add_parser("watch", help="record every write of a field made by the methods of its class")
    watch.add_argument("field", help="Class.field")
    watch.add_argument("--in", dest="scope", help="Class or Class.pattern whose methods are searched for writes; default: all methods of the field's class")
    watch.add_argument("--all", action="store_true", help="also record writes that store the value already there")
    watch.add_argument("--stack", type=int, default=8)
    watch.add_argument("--depth", type=int, default=0)
    watch.add_argument("--limit", type=int, default=20)
    watch.add_argument("--ttl", type=float, default=600)

    unhook = commands.add_parser("unhook", help="remove a hook")
    unhook.add_argument("hook_id", help="hook id or all")

    commands.add_parser("hooks", help="list hooks with hit counts and timing stats")

    events = commands.add_parser("events", help="read recorded calls; without --since returns only new ones")
    events.add_argument("--wait", type=float, default=0, help="seconds to wait for the first event (max 60)")
    events.add_argument("--since", type=int, help="sequence number to read from; 0 replays the buffer")
    events.add_argument("--limit", type=int, default=50)

    commands.add_parser("reset", help="remove all hooks, drop events and session variables")

    profile = commands.add_parser("profile", help="sample the main thread's stack and show where its time goes")
    profile.add_argument("action", choices=["start", "stop", "report"])
    profile.add_argument("--interval", type=float, default=1.0, help="start: milliseconds between samples")
    profile.add_argument("--target", default="", help="report: only time under the first frame containing this, e.g. ChatActivity.createView")
    profile.add_argument("--depth", type=int, default=6, help="report: call levels to show")
    profile.add_argument("--min", type=float, default=4.0, help="report: hide branches below this percent")
    profile.add_argument("--self", dest="self_time", action="store_true", help="report: rank the innermost frames instead of the call tree")

    snippet = commands.add_parser("snippet", help="run a built-in snippet: " + ", ".join(SNIPPETS))
    snippet.add_argument("name", choices=sorted(SNIPPETS))

    instances = commands.add_parser("instances", help="list live objects of a class; the list is kept as a handle")
    instances.add_argument("class_name")
    instances.add_argument("--subclasses", action="store_true")
    instances.add_argument("--gc", action="store_true", help="collect garbage first, to see only reachable objects")

    screenshot = commands.add_parser("screenshot", help="save a PNG of the screen")
    screenshot.add_argument("path", nargs="?")

    find = commands.add_parser("find", help="list visible views by text or class with their screen position")
    find.add_argument("--text", help="part of the view's text or accessibility label, any case")
    find.add_argument("--view", help="part of the view's class name, any case")

    tap = commands.add_parser("tap", help="tap screen coordinates or a view found like find")
    tap.add_argument("x", nargs="?", type=int)
    tap.add_argument("y", nargs="?", type=int)
    tap.add_argument("--text")
    tap.add_argument("--view")
    tap.add_argument("--index", type=int, help="which match to tap when several views match")
    tap.add_argument("--long", action="store_true", help="long press")

    swipe = commands.add_parser("swipe", help="swipe between two points")
    for name in ("x1", "y1", "x2", "y2"):
        swipe.add_argument(name, type=int)
    swipe.add_argument("--ms", type=int, default=300)

    text = commands.add_parser("text", help="type text into the focused field")
    text.add_argument("value")

    commands.add_parser("back", help="press the back button")

    open_command = commands.add_parser("open", help="open a chat by dialog id, a t.me or tg:// link, or a fragment class")
    open_command.add_argument("target")

    logs = commands.add_parser("logs", help="the app's logcat lines with epoch-ms timestamps, comparable to event time")
    logs.add_argument("--since", type=float, default=60, help="seconds back from now")
    logs.add_argument("--grep", help="regular expression over 'tag: message'")
    logs.add_argument("--level", default="V", choices=list(LOG_LEVELS) + list(LOG_LEVELS.lower()))
    logs.add_argument("--lines", type=int, default=200, help="keep the last N matching lines")
    logs.add_argument("--all", action="store_true", help="keep the dev server's own lines")

    parser.set_defaults(command_names=tuple(commands.choices))
    if narrow:
        parser.command_help = [(action.dest, action.help or "") for action in commands._get_subactions()]
        parser.narrow = True
        for name, item in commands.choices.items():
            item.narrow = True
            item.prog = name
    return parser


def split_target(target: str) -> Tuple[str, str]:
    class_name, separator, member = target.rpartition(".")
    if not separator or not class_name or not member:
        raise ConsoleError("target must look like package.Class.member")
    return class_name, member


def build_payload(args: argparse.Namespace) -> Tuple[dict, float]:
    if args.command == "ping":
        return {"@": "ping"}, 10
    if args.command == "eval":
        if args.file or args.code in (None, "-"):
            raise ConsoleError("give the code on the command line")
        payload = {
            "@": "debug_eval", "code": args.code, "thread": args.thread,
            "timeout": args.timeout, "depth": args.depth,
        }
        return payload, args.timeout + 10
    if args.command == "snippet":
        thread, code = SNIPPETS[args.name]
        return {"@": "debug_eval", "code": code, "thread": thread, "timeout": 20, "depth": 0}, 30
    if args.command == "profile":
        if args.action == "start":
            code = PROFILE_CODE + "\n_profile_start(%r)\n" % args.interval
        elif args.action == "stop":
            code = "_profile_stop()\n"
        else:
            code = "_profile_report(%r, %r, %r, %r)\n" % (args.target, args.depth, args.min / 100.0, args.self_time)
        return {"@": "debug_eval", "code": code, "thread": "server", "timeout": 170, "depth": 0}, 180
    if args.command == "instances":
        code = INSTANCES_CODE % (args.gc, args.class_name, args.subclasses)
        return {"@": "debug_eval", "code": code, "thread": "server", "timeout": 60, "depth": 0}, 70
    if args.command == "open":
        return {"@": "debug_eval", "code": OPEN_CODE % args.target, "thread": "ui", "timeout": 20, "depth": 0}, 30
    if args.command == "hook":
        class_name, method = split_target(args.target)
        payload = {
            "@": "debug_hook", "class": class_name, "method": method,
            "capture": args.capture, "watch": args.watch, "stats": args.stats,
            "args": not args.no_args, "result": not args.no_result,
            "stack": args.stack, "depth": args.depth, "limit": args.limit, "ttl": args.ttl,
            "interval_ms": args.interval, "condition": args.condition,
            "before": args.before, "after": args.after,
        }
        if args.params is not None:
            payload["params"] = [name.strip() for name in args.params.split(",") if name.strip()]
        if args.site:
            kind, _, target = args.site.partition(":")
            site = {"kind": kind, "target": target, "occurrence": args.occurrence}
            if args.site_params is not None:
                site["params"] = [name.strip() for name in args.site_params.split(",") if name.strip()]
            payload["site"] = site
        return payload, 300
    if args.command == "watch":
        owner, _ = split_target(args.field)
        scope_class, scope_method = owner, "*"
        if args.scope:
            if any(char in args.scope for char in "*?["):
                scope_class, scope_method = split_target(args.scope)
            else:
                scope_class = args.scope
        payload = {
            "@": "debug_hook", "class": scope_class, "method": scope_method,
            "stack": args.stack, "depth": args.depth, "limit": args.limit, "ttl": args.ttl,
            "site": {"kind": "write", "target": args.field, "occurrence": -1, "changed_only": not args.all},
        }
        return payload, 300
    if args.command == "unhook":
        return {"@": "debug_unhook", "hook_id": args.hook_id}, 60
    if args.command == "hooks":
        return {"@": "debug_hooks"}, 30
    if args.command == "events":
        payload = {"@": "debug_events", "wait": min(args.wait, 60), "limit": args.limit}
        if args.since is not None:
            payload["since"] = args.since
        return payload, min(args.wait, 60) + 15
    if args.command == "reset":
        return {"@": "debug_reset"}, 60
    raise ConsoleError(f"unknown command {args.command}")


def find_views(evaluate: Callable[..., Dict[str, Any]], text: Optional[str], view: Optional[str], limit: int = 40) -> list:
    if text is None and view is None:
        raise ConsoleError("give --text or --view")
    code = FIND_CODE % (FIND_MARKER, text.lower() if text else None, view.lower() if view else None, limit)
    output = evaluate(code).get("output", "")
    for line in output.splitlines():
        if line.startswith(FIND_MARKER):
            return json.loads(line[len(FIND_MARKER):])
    raise ConsoleError("the view search returned nothing readable")


def format_views(views: list) -> str:
    lines = []
    for index, item in enumerate(views):
        text = f" {item['text']!r}" if item["text"] else ""
        lines.append(f"[{index}] {item['class']} at {item['cx']},{item['cy']} ({item['w']}x{item['h']}){text}\n")
    return "".join(lines)


def resolve_tap(args: argparse.Namespace, evaluate: Callable[..., Dict[str, Any]]) -> Tuple[int, int, str]:
    if args.x is not None and args.y is not None:
        return args.x, args.y, ""
    views = find_views(evaluate, args.text, args.view)
    if not views:
        raise ConsoleError("no visible view matches")
    if len(views) > 1 and args.index is None:
        raise ConsoleError(f"{format_views(views)}{len(views)} views match; pick one with --index N")
    index = args.index or 0
    if index >= len(views):
        raise ConsoleError(f"--index {index} is out of range, {len(views)} views match")
    return views[index]["cx"], views[index]["cy"], format_views([views[index]])


def filter_logs(raw: str, grep: Optional[str], level: str, keep_noise: bool, limit: int) -> List[str]:
    try:
        pattern = re.compile(grep) if grep else None
    except re.error as e:
        raise ConsoleError(f"--grep is not a regular expression: {e}")
    minimum = LOG_LEVELS.index(level.upper())
    lines = []
    for line in raw.splitlines():
        match = LOG_LINE.match(line)
        if not match:
            continue
        seconds, fraction, line_level, tag, message = match.groups()
        if LOG_LEVELS.index(line_level) < minimum:
            continue
        if not keep_noise and LOG_NOISE.search(message):
            continue
        text = f"{tag}: {message}"
        if pattern and not pattern.search(text):
            continue
        lines.append(f"{seconds}{fraction[:3].ljust(3, '0')} {line_level} {text}")
    return lines[-limit:] if limit > 0 else []


def render(response: Dict[str, Any]) -> Tuple[str, Optional[str], int]:
    response = dict(response)
    response.pop("#", None)
    output = response.pop("output", None)
    error = response.pop("error", None)
    text = ""
    if output:
        text += output if output.endswith("\n") else output + "\n"
        if response == {"value": None}:
            response = {}
    if response:
        text += json.dumps(response, ensure_ascii=False, indent=2) + "\n"
    if error:
        return text, error, 1
    if not output and not response:
        text += "ok\n"
    return text, None, 0


def split_commands(text: str) -> List[List[str]]:
    known = build_parser().get_default("command_names")
    lines = text.strip("\n").split("\n")
    first, _, rest = lines[0].strip().partition(" ")
    if first in ("help", "--help", "-h") and len(lines) == 1:
        return [[*shlex.split(rest), "--help"]]
    if first not in known or PYTHON_AFTER_NAME.match(rest):
        return [["eval", "--", text]] if text.strip() else []
    result = []
    index = 0
    while index < len(lines):
        line = lines[index].strip()
        index += 1
        if not line:
            continue
        try:
            argv = shlex.split(line)
        except ValueError as e:
            raise ConsoleError(f"{line}: {e}")
        if argv[0] == "eval" and all(part.startswith("-") or argv[position - 1] in EVAL_VALUE_FLAGS
                                     for position, part in enumerate(argv) if position > 0):
            code = "\n".join(lines[index:])
            if code.strip():
                result.append(argv + ["--", code])
                break
        result.append(argv)
    return result


SCREEN_COMMANDS = ("tap", "swipe", "text", "back", "open")


def uses_screen(text: str) -> bool:
    try:
        return any(argv[0] in SCREEN_COMMANDS for argv in split_commands(text))
    except ConsoleError:
        return False


def run(argv: List[str]) -> Dict[str, Any]:
    files: List[str] = []
    try:
        parser = build_parser(prog="", narrow=True)
        if list(argv or []) in (["--help"], ["-h"]):
            lines = ["help <command> shows its options.", "Other text runs as Python.", ""]
            for name, description in parser.command_help:
                lines += [name, *textwrap.wrap(description, NARROW_WIDTH - 2, initial_indent="  ", subsequent_indent="  ")]
            return {"output": "\n".join(lines) + "\n", "code": 0}
        args = parser.parse_args(list(argv or []))
        text = _run_in_app(args, files)
        if text is not None:
            return {"output": text, "code": 0, "files": files}
        payload, _ = build_payload(args)
        action = payload.pop("@")
        if action == "ping":
            response = {"pong": True}
        else:
            from extera_utils import debug_session
            response = debug_session.handle(action, payload)
    except ConsoleExit as e:
        return {"output": str(e), "code": 0}
    except ConsoleError as e:
        return {"output": "", "error": str(e), "code": 2}
    except Exception as e:
        return {"output": "", "error": str(e).splitlines()[0] if str(e) else type(e).__name__, "code": 1}
    text, error, code = render(response)
    result = {"output": text, "code": code}
    if error:
        result["error"] = error
    return result


def run_text(text: str) -> str:
    output = ""
    code = 0
    files: List[str] = []
    try:
        commands = split_commands(text)
    except ConsoleError as e:
        return json.dumps({"output": f"error: {e}\n", "code": 2, "files": []})
    for argv in commands:
        if len(commands) > 1:
            output += f"$ {argv[0] if argv[0] == 'eval' else shlex.join(argv)}\n"
        result = run(argv)
        output += result.get("output") or ""
        if result.get("error"):
            if output and not output.endswith("\n"):
                output += "\n"
            output += f"error: {result['error'].rstrip()}\n"
        files.extend(result.get("files") or [])
        code = result["code"]
        if code:
            break
    return json.dumps({"output": output, "code": code, "files": files}, ensure_ascii=False)


def _evaluate(code: str, thread: str = "ui", timeout: float = 20, depth: int = 0) -> Dict[str, Any]:
    from extera_utils import debug_session

    response = debug_session.handle("debug_eval", {"code": code, "thread": thread, "timeout": timeout, "depth": depth})
    if response.get("error"):
        raise ConsoleError(response["error"])
    return response


def _run_in_app(args: argparse.Namespace, files: List[str]) -> Optional[str]:
    if args.command == "find":
        views = find_views(_evaluate, args.text, args.view)
        return format_views(views) if views else "no visible view matches\n"
    if args.command == "tap":
        x, y, listing = resolve_tap(args, _evaluate)
        _pointer(x, y, x, y, 700 if args.long else 50)
        return f"{listing}tapped {x},{y}\n"
    if args.command == "swipe":
        _pointer(args.x1, args.y1, args.x2, args.y2, args.ms)
        return "ok\n"
    if args.command == "text":
        _type(args.value)
        return "ok\n"
    if args.command == "back":
        _back()
        return "ok\n"
    if args.command == "logs":
        lines = filter_logs(_read_logcat(args.since), args.grep, args.level, args.all, args.lines)
        return "".join(line + "\n" for line in lines) if lines else "no matching log lines\n"
    if args.command == "screenshot":
        from com.exteragram.messenger.plugins.debug.console import DebugScreenshot

        _off_ui_thread()
        try:
            path = str(DebugScreenshot.capture())
        except Exception as e:
            raise ConsoleError(f"the screen was not captured: {str(e).splitlines()[0]}")
        files.append(path)
        return f"{path}; tap coordinates are pixels of this image\n"
    return None


def _off_ui_thread() -> None:
    from android.os import Looper

    if Looper.myLooper() == Looper.getMainLooper():
        raise ConsoleError("this command cannot run on the UI thread")


def _on_ui(call: Callable[[], Any], timeout: float = 10) -> Any:
    import threading

    from android_utils import run_on_ui_thread

    _off_ui_thread()
    done = threading.Event()
    state: Dict[str, Any] = {}

    def run():
        try:
            state["value"] = call()
        except BaseException as e:
            state["error"] = str(e).splitlines()[0] if str(e) else type(e).__name__
        finally:
            done.set()

    run_on_ui_thread(run)
    if not done.wait(timeout):
        raise ConsoleError(f"the UI thread did not answer in {timeout:.0f}s")
    if "error" in state:
        raise ConsoleError(state["error"])
    return state.get("value")


def _roots() -> List[Any]:
    from org.telegram.messenger import AndroidUtilities

    views = AndroidUtilities.allGlobalViews()
    return [] if views is None else [
        root for root in reversed(list(views.toArray()))
        if root.getVisibility() == 0 and root.isAttachedToWindow()
    ]


def _pointer(x1: int, y1: int, x2: int, y2: int, duration_ms: int) -> None:
    import time

    from android.os import SystemClock
    from android.view import InputDevice, MotionEvent
    from java import jarray, jfloat, jint, jlong

    target: Dict[str, Any] = {}
    down = SystemClock.uptimeMillis()

    def send(action: int, x: float, y: float) -> None:
        def dispatch():
            if action == MotionEvent.ACTION_DOWN:
                location = jarray(jint)([0, 0])
                for root in _roots():
                    root.getLocationOnScreen(location)
                    if location[0] <= x < location[0] + root.getWidth() and location[1] <= y < location[1] + root.getHeight():
                        target.update(root=root, x=location[0], y=location[1])
                        break
                else:
                    raise ConsoleError(f"no window of the app is at {x:.0f},{y:.0f}")
            event = MotionEvent.obtain(
                jlong(down), jlong(SystemClock.uptimeMillis()), action,
                jfloat(x - target["x"]), jfloat(y - target["y"]), 0,
            )
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN)
            try:
                target["root"].dispatchTouchEvent(event)
            finally:
                event.recycle()

        _on_ui(dispatch)

    send(MotionEvent.ACTION_DOWN, x1, y1)
    try:
        if (x1, y1) == (x2, y2):
            time.sleep(duration_ms / 1000.0)
        else:
            steps = max(2, duration_ms // 10)
            for step in range(1, steps + 1):
                time.sleep(duration_ms / 1000.0 / steps)
                fraction = step / steps
                send(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * fraction, y1 + (y2 - y1) * fraction)
    finally:
        send(MotionEvent.ACTION_UP, x2, y2)


def _back() -> None:
    from android.os import SystemClock
    from android.view import KeyEvent
    from java import jlong

    def dispatch():
        for root in _roots():
            if root.hasWindowFocus():
                now = SystemClock.uptimeMillis()
                for action in (KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP):
                    root.getViewRootImpl().dispatchInputEvent(KeyEvent(jlong(now), jlong(now), action, KeyEvent.KEYCODE_BACK, 0))
                return
        raise ConsoleError("no window of the app has focus")

    _on_ui(dispatch)


def _type(value: str) -> None:
    from android.text import Editable

    def insert():
        for root in _roots():
            focused = root.findFocus()
            if focused is None or not hasattr(focused, "getSelectionStart"):
                continue
            text = focused.getText()
            if not Editable.getClass().isInstance(text):
                continue
            start, end = max(focused.getSelectionStart(), 0), max(focused.getSelectionEnd(), 0)
            text.replace(min(start, end), max(start, end), value)
            return
        raise ConsoleError("no text field has focus; tap one first")

    _on_ui(insert)


def _read_logcat(since: float) -> str:
    import os
    import subprocess
    import time

    command = ["logcat", "-d", "-v", "epoch", "--pid", str(os.getpid()), "-T", f"{time.time() - since:.3f}"]
    try:
        return subprocess.run(command, capture_output=True, timeout=20).stdout.decode("utf-8", "replace")
    except Exception as e:
        raise ConsoleError(f"logcat failed: {str(e).splitlines()[0]}")
