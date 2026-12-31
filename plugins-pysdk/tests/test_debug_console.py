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

from extera_utils import debug_console  # noqa: E402


def payload(*argv: str) -> dict:
    return debug_console.build_payload(debug_console.build_parser().parse_args(list(argv)))[0]


class ParserTest(unittest.TestCase):
    def test_hook_flags_become_the_hook_spec(self):
        spec = payload("hook", "a.B.run", "--params", "int, java.lang.String", "--stack", "8", "--if", "args[0] > 1")
        self.assertEqual((spec["@"], spec["class"], spec["method"]), ("debug_hook", "a.B", "run"))
        self.assertEqual(spec["params"], ["int", "java.lang.String"])
        self.assertEqual((spec["stack"], spec["condition"], spec["limit"]), (8, "args[0] > 1", 20))

    def test_watch_is_a_write_site_over_the_owner(self):
        spec = payload("watch", "a.B.field", "--in", "a.C.update*")
        self.assertEqual((spec["class"], spec["method"]), ("a.C", "update*"))
        self.assertEqual(spec["site"], {"kind": "write", "target": "a.B.field", "occurrence": -1, "changed_only": True})

    def test_eval_needs_inline_code(self):
        self.assertEqual(payload("eval", "1 + 1", "--thread", "server")["thread"], "server")
        with self.assertRaises(debug_console.ConsoleError):
            payload("eval")
        with self.assertRaises(debug_console.ConsoleError):
            payload("eval", "-f", "script.py")

    def test_bad_input_raises_instead_of_exiting(self):
        with self.assertRaises(debug_console.ConsoleError):
            debug_console.build_parser().parse_args(["bogus"])
        with self.assertRaises(debug_console.ConsoleExit) as help_text:
            debug_console.build_parser().parse_args(["hook", "--help"])
        self.assertIn("--capture", str(help_text.exception))


class SplitCommandsTest(unittest.TestCase):
    def test_one_command_per_line(self):
        commands = debug_console.split_commands("hook a.B.run --stack 8\n\nevents --wait 20\n")
        self.assertEqual(commands, [["hook", "a.B.run", "--stack", "8"], ["events", "--wait", "20"]])

    def test_quotes_are_kept_together(self):
        self.assertEqual(debug_console.split_commands("eval 'fragment().getClass()'"), [["eval", "fragment().getClass()"]])

    def test_text_that_is_not_a_command_is_python(self):
        code = "x = fragment()\nx.getClass().getName()"
        self.assertEqual(debug_console.split_commands(code), [["eval", "--", code]])
        self.assertEqual(debug_console.split_commands("  \n"), [])

    def test_eval_without_code_takes_the_following_lines(self):
        commands = debug_console.split_commands("unhook all\neval --thread server\nimport os\n-os.getpid()")
        self.assertEqual(commands, [["unhook", "all"], ["eval", "--thread", "server", "--", "import os\n-os.getpid()"]])
        parsed = debug_console.build_parser().parse_args(commands[1])
        self.assertEqual((parsed.code, parsed.thread), ("import os\n-os.getpid()", "server"))

    def test_help_is_the_parser_help(self):
        self.assertEqual(debug_console.split_commands("help"), [["--help"]])
        self.assertEqual(debug_console.split_commands("help hook"), [["hook", "--help"]])
        import json
        self.assertIn("--capture", json.loads(debug_console.run_text("help hook"))["output"])
        listing = json.loads(debug_console.run_text("help"))["output"]
        self.assertIn("\nhooks\n  list hooks", listing)
        self.assertLessEqual(max(len(line) for line in listing.splitlines()), debug_console.NARROW_WIDTH)

    def test_unbalanced_quotes_are_reported(self):
        with self.assertRaises(debug_console.ConsoleError):
            debug_console.split_commands("eval 'oops")


class RenderTest(unittest.TestCase):
    def test_output_comes_first_and_an_empty_value_is_dropped(self):
        self.assertEqual(debug_console.render({"#": 1, "output": "a", "value": None}), ("a\n", None, 0))
        text, error, code = debug_console.render({"output": "a\n", "value": 2})
        self.assertEqual((text, error, code), ('a\n{\n  "value": 2\n}\n', None, 0))

    def test_empty_answer_is_ok_and_errors_fail(self):
        self.assertEqual(debug_console.render({}), ("ok\n", None, 0))
        self.assertEqual(debug_console.render({"error": "boom"}), ("", "boom", 1))


class LogsTest(unittest.TestCase):
    RAW = "\n".join([
        "--------- beginning of main",
        "  1700000000.123  4242  4242 I tmessages: opened chat",
        "  1700000000.5  4242  4250 W PyObject: Traceback",
        "  1700000001.000  4242  4250 D python.stdout: [log] Received command: x",
    ])

    def test_lines_get_an_epoch_ms_stamp(self):
        lines = debug_console.filter_logs(self.RAW, None, "V", False, 200)
        self.assertEqual(lines, ["1700000000123 I tmessages: opened chat", "1700000000500 W PyObject: Traceback"])

    def test_level_grep_noise_and_limit(self):
        self.assertEqual(len(debug_console.filter_logs(self.RAW, None, "w", False, 200)), 1)
        self.assertEqual(len(debug_console.filter_logs(self.RAW, "chat$", "V", False, 200)), 1)
        self.assertEqual(len(debug_console.filter_logs(self.RAW, None, "V", True, 200)), 3)
        self.assertEqual(debug_console.filter_logs(self.RAW, None, "V", True, 1)[0][:13], "1700000001000")
        self.assertEqual(debug_console.filter_logs(self.RAW, None, "V", True, 0), [])
        with self.assertRaises(debug_console.ConsoleError):
            debug_console.filter_logs(self.RAW, "(", "V", False, 200)


class ViewsTest(unittest.TestCase):
    VIEWS = [
        {"class": "a.Cell", "text": "Settings", "x": 0, "y": 0, "w": 10, "h": 10, "cx": 5, "cy": 6},
        {"class": "a.Cell", "text": "", "x": 0, "y": 20, "w": 10, "h": 10, "cx": 5, "cy": 25},
    ]

    def evaluate(self, views):
        import json
        return lambda code: {"output": debug_console.FIND_MARKER + json.dumps(views)}

    def tap(self, *argv: str, views=None):
        args = debug_console.build_parser().parse_args(["tap", *argv])
        return debug_console.resolve_tap(args, self.evaluate(self.VIEWS if views is None else views))

    def test_coordinates_need_no_search(self):
        self.assertEqual(self.tap("10", "20"), (10, 20, ""))

    def test_one_match_is_tapped_at_its_centre(self):
        x, y, listing = self.tap("--text", "settings", views=self.VIEWS[:1])
        self.assertEqual((x, y), (5, 6))
        self.assertIn("'Settings'", listing)

    def test_several_matches_need_an_index(self):
        with self.assertRaises(debug_console.ConsoleError) as error:
            self.tap("--view", "cell")
        self.assertIn("[1] a.Cell at 5,25", str(error.exception))
        self.assertEqual(self.tap("--view", "cell", "--index", "1")[:2], (5, 25))
        with self.assertRaises(debug_console.ConsoleError):
            self.tap("--view", "cell", "--index", "5")
        with self.assertRaises(debug_console.ConsoleError):
            self.tap("--view", "cell", views=[])


class RunTest(unittest.TestCase):
    def test_usage_errors_and_help_are_answers(self):
        self.assertEqual(debug_console.run(["bogus"])["code"], 2)
        self.assertIn("usage:", debug_console.run(["hook", "--help"])["output"])
        self.assertEqual(debug_console.run(["ping"]), {"output": '{\n  "pong": true\n}\n', "code": 0})
        self.assertEqual(debug_console.run(["eval"])["code"], 2)

    def test_commands_go_through_the_debug_session(self):
        self.assertIn('"value": 42', debug_console.run(["eval", "--thread", "server", "6 * 7"])["output"])

    def test_text_runs_every_command_and_stops_at_a_failure(self):
        import json
        result = json.loads(debug_console.run_text("eval --thread server '1 + 1'\neval --thread server '1 / 0'\nping"))
        self.assertEqual(result["code"], 1)
        self.assertIn("$ eval\n", result["output"])
        self.assertIn('"value": 2', result["output"])
        self.assertIn("error: Traceback", result["output"])
        self.assertNotIn("pong", result["output"])
        self.assertEqual(json.loads(debug_console.run_text("ping"))["output"], '{\n  "pong": true\n}\n')
        self.assertEqual(json.loads(debug_console.run_text("eval 'oops"))["code"], 2)

    def test_screen_commands_are_recognised(self):
        self.assertTrue(debug_console.uses_screen("hooks\ntap --text Settings"))
        self.assertFalse(debug_console.uses_screen("events --wait 5"))
        self.assertFalse(debug_console.uses_screen("tap = 1"))


if __name__ == "__main__":
    unittest.main()
