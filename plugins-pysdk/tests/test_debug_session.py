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

import unittest

import stubs

stubs.install("_sdk_version", "android_utils", "base_plugin", "client_utils", "hook_utils", "log_utils")

from extera_utils import debug_session  # noqa: E402


class EvaluateTest(unittest.TestCase):
    def setUp(self):
        self.session = debug_session.DebugSession()

    def run_code(self, code: str, **kwargs):
        return self.session.evaluate(code, thread="server", **kwargs)

    def test_last_expression_is_returned_and_kept_as_a_handle(self):
        result = self.run_code("x = 20\nx + 1")
        self.assertEqual(result, {"value": 21, "handle": "_1"})
        self.assertEqual(self.run_code("_ + _1")["value"], 42)

    def test_statements_keep_state_between_calls(self):
        self.assertEqual(self.run_code("def twice(v):\n    return v * 2"), {})
        self.assertEqual(self.run_code("twice(4)")["value"], 8)

    def test_print_is_captured_per_call(self):
        self.assertEqual(self.run_code("print('a', 1)"), {"value": None, "output": "a 1\n"})
        self.assertNotIn("output", self.run_code("1"))

    def test_errors_carry_the_traceback(self):
        self.assertIn("ZeroDivisionError", self.run_code("1 / 0")["error"])
        self.assertIn("SyntaxError", self.run_code("def")["error"])

    def test_old_handles_are_dropped(self):
        for index in range(debug_session.MAX_HANDLES + 2):
            self.run_code(str(index + 100))
        self.assertNotIn("_1", self.session.namespace)
        self.assertNotIn("_2", self.session.namespace)
        self.assertIn("_3", self.session.namespace)

    def test_python_containers_are_described_with_a_size(self):
        value = self.run_code("list(range(100))")["value"]
        self.assertEqual(value["size"], 100)
        self.assertEqual(len(value["items"]), debug_session.MAX_ITEMS)
        self.assertEqual(self.run_code("{'a': (1, 2)}")["value"]["entries"]["a"]["items"], [1, 2])

    def test_long_strings_are_clipped(self):
        value = self.run_code(f"'x' * {debug_session.MAX_STRING + 5}")["value"]
        self.assertTrue(value.endswith(f"…({debug_session.MAX_STRING + 5})"))


class PatternTest(unittest.TestCase):
    def test_only_wildcards_are_patterns(self):
        self.assertTrue(debug_session._is_pattern("*"))
        self.assertTrue(debug_session._is_pattern("on*"))
        self.assertFalse(debug_session._is_pattern("onResume"))
        self.assertFalse(debug_session._is_pattern("<init>"))
        self.assertFalse(debug_session._is_pattern(None))


class HandleTest(unittest.TestCase):
    def setUp(self):
        self.addCleanup(debug_session.DebugSession.close)

    def test_eval_action_uses_the_shared_session(self):
        debug_session.handle("debug_eval", {"code": "shared = 5", "thread": "server"})
        self.assertEqual(debug_session.handle("debug_eval", {"code": "shared", "thread": "server"})["value"], 5)

    def test_unknown_thread_and_action_are_reported(self):
        self.assertIn("unknown thread", debug_session.handle("debug_eval", {"code": "1", "thread": "nope"})["error"])
        self.assertIn("unknown debug action", debug_session.handle("debug_nope", {})["error"])

    def test_hook_requires_class_and_method(self):
        with self.assertRaises(debug_session.DebugError):
            debug_session.DebugSession._resolve_members({"class": "a.B"})


if __name__ == "__main__":
    unittest.main()
