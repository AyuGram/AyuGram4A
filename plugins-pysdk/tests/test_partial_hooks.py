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

import importlib.util
import sys
import unittest
from unittest import mock

import stubs


def _load_real_base_plugin():
    stubbed = {
        "_sdk_version",
        "android_utils",
        "extera_utils",
        "extera_utils.lifecycle",
        "file_utils",
        "intents",
        "log_utils",
        "plugin_settings",
    }
    finder = stubs.StubFinder(stubbed)
    saved_modules = {name: sys.modules.get(name) for name in stubbed}
    for name in stubbed:
        sys.modules.pop(name, None)
    sys.meta_path.insert(0, finder)
    try:
        spec = importlib.util.spec_from_file_location("_test_real_base_plugin", stubs.SRC / "base_plugin.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        return module
    finally:
        sys.meta_path.remove(finder)
        for name, previous in saved_modules.items():
            if previous is None:
                sys.modules.pop(name, None)
            else:
                sys.modules[name] = previous


base_plugin = _load_real_base_plugin()


class _FakeJavaList:
    def __init__(self, items: list):
        self._items = items

    def toArray(self):
        return tuple(self._items)


class _FakeJavaClass:
    def __init__(self, name: str):
        self._name = name

    def getName(self):
        return self._name


class _FakeDeliberateThrow(Exception):
    def getClass(self):
        return _FakeJavaClass("com.exteragram.hook.engine.DeliberateThrow")


class _FakeMethod:
    def __init__(self, name: str, params: list, return_type: object):
        self._name = name
        self._params = params
        self._return_type = return_type

    def getName(self):
        return self._name

    def getParameterTypes(self):
        return self._params

    def getReturnType(self):
        return self._return_type


class _FakeConstructor:
    def __init__(self, name: str, params: list, declaring_class: object):
        self._name = name
        self._params = params
        self._declaring_class = declaring_class

    def getName(self):
        return self._name

    def getParameterTypes(self):
        return self._params

    def getDeclaringClass(self):
        return self._declaring_class


class _DummyPlugin(base_plugin.BasePlugin):
    pass


def _make_plugin(plugin_id: str = "test_plugin"):
    plugin = _DummyPlugin()
    plugin.id = plugin_id
    plugin._lifecycle = None
    return plugin


class PartialHooksSdkTest(unittest.TestCase):
    def test_hook_call_site_accepts_constructor_callee(self):
        plugin = _make_plugin()
        in_method = _FakeMethod("replaceTags", ["String", "int"], "SpannableStringBuilder")
        declaring = object()
        callee = _FakeConstructor("java.lang.StringBuilder", ["String"], declaring)
        fake_target = object()
        fake_handle = object()

        fake_hook_target = mock.Mock()
        fake_hook_target.callSite.return_value = fake_target

        with mock.patch.object(base_plugin, "_partial_api", return_value={"HookTarget": fake_hook_target}), \
             mock.patch.object(plugin, "_install_partial", return_value=fake_handle) as install:
            cb = lambda chain: chain.proceed()
            handle = plugin.hook_call_site(in_method, callee, cb, occurrence=0, priority=10)

        self.assertIs(handle, fake_handle)
        fake_hook_target.callSite.assert_called_once_with(in_method, callee, 0)
        install.assert_called_once_with(
            fake_target, cb, 10, ["String"], declaring, "java.lang.StringBuilder in replaceTags"
        )

    def test_hook_call_site_uses_method_return_type(self):
        plugin = _make_plugin()
        in_method = _FakeMethod("buildLayout", [], "void")
        ret = object()
        callee = _FakeMethod("getUserName", ["User"], ret)
        fake_target = object()
        fake_handle = object()

        fake_hook_target = mock.Mock()
        fake_hook_target.callSite.return_value = fake_target

        with mock.patch.object(base_plugin, "_partial_api", return_value={"HookTarget": fake_hook_target}), \
             mock.patch.object(plugin, "_install_partial", return_value=fake_handle) as install:
            cb = lambda chain: chain.proceed()
            handle = plugin.hook_call_site(in_method, callee, cb)

        self.assertIs(handle, fake_handle)
        fake_hook_target.callSite.assert_called_once_with(in_method, callee, -1)
        install.assert_called_once_with(
            fake_target, cb, None, ["User"], ret, "getUserName in buildLayout"
        )

    def test_partial_chain_args_converts_non_iterable_java_list(self):
        java_chain = mock.Mock()
        java_chain.getArgs.return_value = _FakeJavaList(["hello", None, 42])
        wrapped = base_plugin.PartialChain(java_chain, [])
        self.assertEqual(wrapped.args, ["hello", None, 42])

    def test_hook_string_constant_returns_none_when_text_is_none(self):
        plugin = _make_plugin()
        in_method = _FakeMethod("formatShortNumber", ["int", "int[]"], "String")
        with mock.patch.object(plugin, "log") as log_fn:
            result = plugin.hook_string_constant(in_method, None, lambda c: "x")
        self.assertIsNone(result)
        log_fn.assert_called_once()

    def test_hook_return_value_passes_constructor_to_install_partial(self):
        plugin = _make_plugin()
        ctor = _FakeConstructor("DispatchQueue", ["String"], object())
        fake_target = object()
        fake_matcher = mock.Mock()
        fake_matcher.returnValue.return_value = "rv"
        fake_hook_target = mock.Mock()
        fake_hook_target.instruction.return_value = fake_target

        with mock.patch.object(
            base_plugin,
            "_partial_api",
            return_value={"HookTarget": fake_hook_target, "InstructionMatcher": fake_matcher},
        ), mock.patch.object(plugin, "_install_partial", return_value=None) as install:
            cb = lambda chain: chain.proceed()
            self.assertIsNone(plugin.hook_return_value(ctor, cb))

        install.assert_called_once_with(fake_target, cb, None, [None], None, "returns of DispatchQueue")

    def test_negative_or_bool_occurrence_is_rejected(self):
        plugin = _make_plugin()
        in_method = _FakeMethod("foo", [], "int")
        callee = _FakeMethod("bar", [], "int")
        for bad in (-2, -100, True, False, "0"):
            with self.assertRaises(ValueError):
                plugin.hook_call_site(in_method, callee, lambda c: c.proceed(), occurrence=bad)
            with self.assertRaises(ValueError):
                plugin.hook_return_value(in_method, lambda c: c.proceed(), occurrence=bad)

    def test_install_partial_skips_when_plugin_id_is_empty(self):
        plugin = _make_plugin("")
        with mock.patch.object(base_plugin, "_partial_api") as api_fn:
            self.assertIsNone(plugin._install_partial(object(), lambda c: c.proceed(), None, [], None, "desc"))
        api_fn.assert_not_called()

    def test_interceptor_does_not_log_proceed_or_deliberate_exceptions_but_logs_plugin_bugs(self):
        plugin = _make_plugin()
        with mock.patch.object(base_plugin, "_PARTIAL_API", None):
            with mock.patch.object(base_plugin.PluginsController, "getInstance") as get_inst:
                get_inst.return_value = mock.Mock(addPartialHook=mock.Mock())
                finder = stubs.StubFinder({"java", "java.lang", "com.exteragram.hook"})
                sys.meta_path.insert(0, finder)
                try:
                    api = base_plugin._partial_api()
                finally:
                    sys.meta_path.remove(finder)

        InterceptorCls = api["Interceptor"]

        proceed_exc = RuntimeError("from original")
        java_chain = mock.Mock()
        java_chain.proceed.side_effect = proceed_exc
        with mock.patch.object(base_plugin, "log") as log_fn:
            with self.assertRaises(RuntimeError) as ctx:
                InterceptorCls(plugin, lambda c: c.proceed(), [], None).intercept(java_chain)
        self.assertIs(ctx.exception, proceed_exc)
        log_fn.assert_not_called()

        deliberate = _FakeDeliberateThrow("boom")
        java_chain2 = mock.Mock()
        java_chain2.throwToCaller.side_effect = deliberate
        with mock.patch.object(base_plugin, "log") as log_fn:
            with self.assertRaises(_FakeDeliberateThrow) as ctx:
                InterceptorCls(plugin, lambda c: c.throw_to_caller(RuntimeError("boom")), [], None).intercept(java_chain2)
        self.assertIs(ctx.exception, deliberate)
        log_fn.assert_not_called()

        java_chain3 = mock.Mock()
        with mock.patch.object(base_plugin, "log") as log_fn:
            with self.assertRaises(TypeError):
                InterceptorCls(plugin, lambda c: c.throw_to_caller(None), [], None).intercept(java_chain3)
        log_fn.assert_called_once()

        java_chain4 = mock.Mock()
        with mock.patch.object(base_plugin, "log") as log_fn:
            with self.assertRaises(ZeroDivisionError):
                InterceptorCls(plugin, lambda c: 1 / 0, [], None).intercept(java_chain4)
        log_fn.assert_called_once()


if __name__ == "__main__":
    unittest.main()
