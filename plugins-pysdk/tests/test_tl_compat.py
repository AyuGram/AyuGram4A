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
import importlib.util
import sys
import tempfile
import types
import unittest
import warnings
import zipfile
from pathlib import Path

TESTS_DIR = Path(__file__).resolve().parent
SDK_ROOT = TESTS_DIR.parent
SRC_DIR = SDK_ROOT / "src"
TOOLS_DIR = SDK_ROOT / "tools"
REPO_ROOT = SDK_ROOT.parent
OLD_NAMES_PATH = REPO_ROOT / "Tools" / "old_method_names.txt"

if str(SRC_DIR) not in sys.path:
    sys.path.insert(0, str(SRC_DIR))


def _load_build_sdk():
    spec = importlib.util.spec_from_file_location("build_sdk_mod", TOOLS_DIR / "build_sdk.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def _build_compat_data_module():
    build_sdk = _load_build_sdk()
    code = build_sdk.generate_tl_compat_data(OLD_NAMES_PATH)
    mod = types.ModuleType("extera_utils._tl_compat_data")
    exec(code, mod.__dict__)
    return mod


class _FakeField:
    def __init__(self, attr_name: str):
        self._attr_name = attr_name
        self.accessible = False

    def setAccessible(self, flag: bool):
        self.accessible = flag

    def getInt(self, obj):
        if not self.accessible:
            raise RuntimeError("IllegalAccessException")
        return getattr(obj, self._attr_name)


class _FakeJavaClassObj:
    def __init__(self, fqn: str, declared_fields: dict[str, _FakeField] | None = None):
        self._fqn = fqn
        self._declared_fields = declared_fields or {}

    def getName(self):
        return self._fqn

    def getDeclaredField(self, name: str):
        if name not in self._declared_fields:
            raise RuntimeError(f"NoSuchFieldException: {name}")
        return self._declared_fields[name]

    def __repr__(self):
        return f"Class<{self._fqn}>"


class _FakeJavaMeta(type):
    pass


class _GetClassDescriptor:
    def __get__(self, instance, owner):
        return lambda: owner._java_class_obj


def _make_java_class(
    fqn: str,
    bases: tuple = (),
    attrs: dict | None = None,
    declared_fields: dict[str, _FakeField] | None = None,
):
    ns = {
        "_fqn": fqn,
        "_java_class_obj": _FakeJavaClassObj(fqn, declared_fields),
        "getClass": _GetClassDescriptor(),
    }
    if attrs:
        ns.update(attrs)
    return _FakeJavaMeta(fqn.rsplit(".", 1)[-1], bases, ns)


class _FakeTLEnumObject(metaclass=_FakeJavaMeta):
    _fqn = "org.telegram.tgnet.TLEnumObject"
    _java_class_obj = _FakeJavaClassObj("org.telegram.tgnet.TLEnumObject")
    getClass = _GetClassDescriptor()

    def __init__(self, value):
        self.value = value


def _make_enum_value(enum_cls, name: str, constructor: int):
    obj = enum_cls()
    obj._name = name
    obj._private_constructor = constructor
    return obj


class TlCompatTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls._compat_data_mod = _build_compat_data_module()

    def setUp(self):
        self._saved_compat_data = sys.modules.get("extera_utils._tl_compat_data")
        sys.modules["extera_utils._tl_compat_data"] = self._compat_data_mod

        from extera_utils import _tl_compat

        self.compat = _tl_compat
        self._saved_import = builtins.__import__
        self._saved_java = sys.modules.get("java")

        self.TLObject = _make_java_class("org.telegram.tgnet.TLObject")
        self.RequestDelegate = _make_java_class("org.telegram.tgnet.RequestDelegate")
        self.BuildVars = _make_java_class("org.telegram.messenger.BuildVars")
        self.TLRPC_Message = _make_java_class("org.telegram.tgnet.TLRPC$Message", (self.TLObject,))
        self.TLRPC_Real = _make_java_class(
            "org.telegram.tgnet.TLRPC",
            attrs={"LAYER": 239, "Message": self.TLRPC_Message},
        )
        self.TL_account_Real = _make_java_class(
            "org.telegram.tgnet.tl.TL_account",
            attrs={"ExistingKept": _make_java_class("org.telegram.tgnet.tl.TL_account$ExistingKept")},
        )
        self.TLGen_User = _make_java_class("org.telegram.tlgen.TLGen_User", (self.TLObject,))
        self.TLGen_User_user = _make_java_class("org.telegram.tlgen.TLGen_User_user", (self.TLGen_User,))
        self.TLGen_Chat = _make_java_class("org.telegram.tlgen.TLGen_Chat", (self.TLObject,))
        self.TLMethod_messages_getHistory = _make_java_class(
            "org.telegram.tlgen.TLMethod_messages_getHistory", (self.TLObject,)
        )
        self.TLMethod_payments_getConnectedStarRefBot = _make_java_class(
            "org.telegram.tlgen.TLMethod_payments_getConnectedStarRefBot", (self.TLObject,)
        )
        self.TLMethod_payments_getStarsStatus = _make_java_class(
            "org.telegram.tlgen.TLMethod_payments_getStarsStatus", (self.TLObject,)
        )
        self.TLGen_Update_updateNewMessage = _make_java_class(
            "org.telegram.tlgen.TLGen_Update_updateNewMessage", (self.TLObject,)
        )

        private_ctor_fields = {"constructor": _FakeField("_private_constructor")}
        self.TLGen_Bool = _make_java_class("org.telegram.tlgen.TLGen_Bool", declared_fields=private_ctor_fields)
        self.TLGen_Bool.boolTrue = _make_enum_value(self.TLGen_Bool, "boolTrue", -1720552011)
        self.TLGen_Bool.boolFalse = _make_enum_value(self.TLGen_Bool, "boolFalse", -1132882121)

        def _bool_deserialize(stream, constructor, exception):
            if constructor == -1720552011:
                return self.TLGen_Bool.boolTrue
            if constructor == -1132882121:
                return self.TLGen_Bool.boolFalse
            return None

        self.TLGen_Bool.TLdeserialize = staticmethod(_bool_deserialize)

        self.TLGen_BaseTheme = _make_java_class(
            "org.telegram.tlgen.TLGen_BaseTheme",
            declared_fields=private_ctor_fields,
        )
        self.TLGen_BaseTheme.baseThemeDay = _make_enum_value(self.TLGen_BaseTheme, "baseThemeDay", -69724536)
        self.TLGen_BaseTheme.baseThemeNight = _make_enum_value(self.TLGen_BaseTheme, "baseThemeNight", -1212997976)

        def _theme_deserialize(stream, constructor, exception):
            if constructor == -69724536:
                return self.TLGen_BaseTheme.baseThemeDay
            return None

        self.TLGen_BaseTheme.TLdeserialize = staticmethod(_theme_deserialize)

        self.TLGen_ReportReason = _make_java_class(
            "org.telegram.tlgen.TLGen_ReportReason",
            declared_fields=private_ctor_fields,
        )
        self.TLGen_ReportReason.inputReportReasonSpam = _make_enum_value(
            self.TLGen_ReportReason, "inputReportReasonSpam", 1490799288
        )

        self.recorded_encoded = None
        self.recorded_aliases = None
        self.set_alias_calls = 0
        self.cleared_aliases = 0
        test_case = self

        class _FakeController:
            @staticmethod
            def getInstance():
                return test_case._controller_inst

            def setEventHookAliases(self, encoded):
                test_case.set_alias_calls += 1
                test_case.recorded_encoded = encoded
                parsed = {}
                if encoded:
                    for line in encoded.splitlines():
                        new_name, old_name = line.split("\t", 1)
                        parsed[new_name] = old_name
                test_case.recorded_aliases = parsed

            def clearEventHookAliases(self):
                test_case.cleared_aliases += 1

        self._controller_inst = _FakeController()
        self.PluginsController = _make_java_class(
            "com.exteragram.messenger.plugins.PluginsController",
            attrs={"getInstance": staticmethod(lambda: self._controller_inst)},
        )

        self.classes = {
            "org.telegram.tgnet.TLRPC": self.TLRPC_Real,
            "org.telegram.tgnet.TLRPC$Message": self.TLRPC_Message,
            "org.telegram.tgnet.TLObject": self.TLObject,
            "org.telegram.tgnet.RequestDelegate": self.RequestDelegate,
            "org.telegram.tgnet.TLEnumObject": _FakeTLEnumObject,
            "org.telegram.tgnet.tl.TL_account": self.TL_account_Real,
            "org.telegram.messenger.BuildVars": self.BuildVars,
            "org.telegram.tlgen.TLGen_User": self.TLGen_User,
            "org.telegram.tlgen.TLGen_User_user": self.TLGen_User_user,
            "org.telegram.tlgen.TLGen_Chat": self.TLGen_Chat,
            "org.telegram.tlgen.TLMethod_messages_getHistory": self.TLMethod_messages_getHistory,
            "org.telegram.tlgen.TLMethod_payments_getConnectedStarRefBot": self.TLMethod_payments_getConnectedStarRefBot,
            "org.telegram.tlgen.TLMethod_payments_getStarsStatus": self.TLMethod_payments_getStarsStatus,
            "org.telegram.tlgen.TLGen_Update_updateNewMessage": self.TLGen_Update_updateNewMessage,
            "org.telegram.tlgen.TLGen_Bool": self.TLGen_Bool,
            "org.telegram.tlgen.TLGen_BaseTheme": self.TLGen_BaseTheme,
            "org.telegram.tlgen.TLGen_ReportReason": self.TLGen_ReportReason,
            "[Lorg.telegram.tlgen.TLGen_User;": _make_java_class("[Lorg.telegram.tlgen.TLGen_User;"),
            "[Lorg/telegram/tlgen/TLGen_User;": _make_java_class("[Lorg/telegram/tlgen/TLGen_User;"),
            "com.exteragram.messenger.plugins.PluginsController": self.PluginsController,
        }

        def fake_jclass(name):
            if name not in self.classes:
                raise Exception(f"ClassNotFoundException: {name}")
            return self.classes[name]

        self.fake_java = types.ModuleType("java")
        self.fake_java.__path__ = []
        self.fake_java.jclass = fake_jclass
        sys.modules["java"] = self.fake_java

        real_python_import = self._saved_import

        def fake_chaquopy_import(name, globals=None, locals=None, fromlist=(), level=0):
            if level == 0 and name in ("org.telegram.tgnet", "org.telegram.tgnet.tl", "org.telegram.messenger") and fromlist:
                ns = types.SimpleNamespace()
                for item in fromlist:
                    if name == "org.telegram.tgnet" and item == "tl":
                        setattr(ns, item, types.SimpleNamespace())
                        continue
                    fqn = f"{name}.{item}"
                    if fqn not in self.classes:
                        raise ImportError(f"cannot import name '{item}' from '{name}'")
                    setattr(ns, item, self.classes[fqn])
                return ns
            if level == 0 and name == "org.telegram" and fromlist == ("messenger",):
                return types.SimpleNamespace(messenger=types.SimpleNamespace(BuildVars=self.BuildVars))
            return real_python_import(name, globals, locals, fromlist, level)

        builtins.__import__ = fake_chaquopy_import
        self.compat.uninstall()
        self.compat._data_loaded = False

    def tearDown(self):
        self.compat.uninstall()
        builtins.__import__ = self._saved_import
        if self._saved_java is None:
            sys.modules.pop("java", None)
        else:
            sys.modules["java"] = self._saved_java
        if self._saved_compat_data is None:
            sys.modules.pop("extera_utils._tl_compat_data", None)
        else:
            sys.modules["extera_utils._tl_compat_data"] = self._saved_compat_data

    def test_from_tgnet_imports_and_isinstance(self):
        self.compat.install()
        from org.telegram.tgnet import RequestDelegate, TLObject, TLRPC

        self.assertIs(RequestDelegate, self.RequestDelegate)
        self.assertIs(TLObject, self.TLObject)
        self.assertEqual(TLRPC.LAYER, 239)
        self.assertIs(TLRPC.Message, self.TLRPC_Message)
        self.assertIs(TLRPC.User, self.TLGen_User)
        self.assertIs(TLRPC.TL_user, self.TLGen_User_user)
        self.assertIs(TLRPC.Chat, self.TLGen_Chat)
        self.assertIs(TLRPC.TL_messages_getHistory, self.TLMethod_messages_getHistory)

        real_user = self.TLGen_User_user()
        self.assertIsInstance(real_user, TLRPC.User)
        self.assertIsInstance(real_user, TLRPC.TL_user)
        self.assertNotIsInstance(real_user, TLRPC.Chat)
        self.assertTrue(issubclass(TLRPC.TL_user, TLRPC.User))

        with self.assertRaises(AttributeError):
            _ = TLRPC.DefinitelyDoesNotExist

    def test_deleted_and_existing_tl_outer_classes_and_import_forms(self):
        self.compat.install()
        from org.telegram.tgnet.tl import TL_account, TL_payments, TL_stars, TL_update

        self.assertIs(TL_account.ExistingKept, self.TL_account_Real.ExistingKept)
        self.assertIs(TL_payments.getConnectedStarRefBot, self.TLMethod_payments_getConnectedStarRefBot)
        self.assertIs(TL_stars.TL_payments_getStarsStatus, self.TLMethod_payments_getStarsStatus)
        self.assertIs(TL_update.TL_updateNewMessage, self.TLGen_Update_updateNewMessage)

        from org.telegram.tgnet.TLRPC import User, Message
        self.assertIs(User, self.TLGen_User)
        self.assertIs(Message, self.TLRPC_Message)

        from org.telegram.tgnet.tl.TL_payments import getConnectedStarRefBot
        self.assertIs(getConnectedStarRefBot, self.TLMethod_payments_getConnectedStarRefBot)

        from org.telegram.tgnet import TLRPC as tlrpc_alias, tl as tl_pkg
        self.assertIs(tlrpc_alias.User, self.TLGen_User)
        self.assertIs(tl_pkg.TL_payments.getConnectedStarRefBot, self.TLMethod_payments_getConnectedStarRefBot)

        import org.telegram.tgnet.TLRPC as direct_tlrpc
        self.assertIs(direct_tlrpc.User, self.TLGen_User)

        import org.telegram.tgnet.tl.TL_payments as direct_payments
        self.assertIs(direct_payments.getConnectedStarRefBot, self.TLMethod_payments_getConnectedStarRefBot)

        import org.telegram.tgnet.TLRPC
        self.assertIs(org.telegram.tgnet.TLRPC.User, self.TLGen_User)
        self.assertIs(org.telegram.messenger.BuildVars, self.BuildVars)

    def test_captured_import_after_uninstall_does_not_crash(self):
        self.compat.install()
        captured_import = builtins.__import__
        self.compat.uninstall()

        mod = captured_import("json", globals(), locals(), (), 0)
        self.assertTrue(hasattr(mod, "loads"))

    def test_jclass_and_resolve_class_name(self):
        self.compat.install()
        import java

        self.assertIs(java.jclass("org.telegram.tgnet.TLRPC$User"), self.TLGen_User)
        self.assertIs(java.jclass("org/telegram/tgnet/TLRPC$User"), self.TLGen_User)
        self.assertIs(java.jclass("org.telegram.tgnet.TLRPC.User"), self.TLGen_User)
        self.assertIs(java.jclass("org.telegram.tgnet.TLRPC$Message"), self.TLRPC_Message)
        self.assertIs(
            java.jclass("org.telegram.tgnet.tl.TL_payments$getConnectedStarRefBot"),
            self.TLMethod_payments_getConnectedStarRefBot,
        )
        self.assertIs(
            java.jclass("org.telegram.tgnet.tl.TL_stars$TL_payments_getStarsStatus"),
            self.TLMethod_payments_getStarsStatus,
        )
        self.assertIs(java.jclass("org.telegram.tgnet.TLRPC").User, self.TLGen_User)
        self.assertIs(
            java.jclass("org.telegram.tgnet.tl.TL_payments").getConnectedStarRefBot,
            self.TLMethod_payments_getConnectedStarRefBot,
        )
        self.assertEqual(
            java.jclass("[Lorg.telegram.tgnet.TLRPC$User;")._fqn,
            "[Lorg.telegram.tlgen.TLGen_User;",
        )
        self.assertEqual(
            self.compat.resolve_class_name("[Lorg/telegram/tgnet/TLRPC$User;"),
            "[Lorg/telegram/tlgen/TLGen_User;",
        )
        self.assertEqual(
            self.compat.resolve_class_name("org.telegram.tgnet.TLRPC$Bool"),
            "org.telegram.tgnet.TLEnumObject",
        )
        self.assertEqual(
            self.compat.resolve_class_name("org.telegram.tgnet.TLRPC$TL_baseThemeDay"),
            "org.telegram.tlgen.TLGen_BaseTheme",
        )
        self.assertEqual(
            self.compat.resolve_class_name("org.telegram.tgnet.TLRPC$Message"),
            "org.telegram.tgnet.TLRPC$Message",
        )

    def test_enum_constants_non_bool_enums_reflection_and_bool_deserialize(self):
        self.compat.install()
        from org.telegram.tgnet import TLRPC

        eo_true = _FakeTLEnumObject(self.TLGen_Bool.boolTrue)
        eo_false = _FakeTLEnumObject(self.TLGen_Bool.boolFalse)

        self.assertIsInstance(eo_true, TLRPC.TL_boolTrue)
        self.assertNotIsInstance(eo_false, TLRPC.TL_boolTrue)
        self.assertIsInstance(eo_false, TLRPC.TL_boolFalse)
        self.assertIsInstance(eo_true, TLRPC.Bool)
        self.assertIsInstance(eo_false, TLRPC.Bool)
        self.assertIsInstance(eo_true, (TLRPC.TL_boolTrue, TLRPC.TL_boolFalse))
        self.assertTrue(issubclass(TLRPC.TL_boolTrue, TLRPC.Bool))
        self.assertTrue(issubclass(TLRPC.TL_boolFalse, TLRPC.Bool))
        self.assertEqual(TLRPC.Bool.getClass().getName(), "org.telegram.tgnet.TLEnumObject")

        deser_true = TLRPC.Bool.TLdeserialize(None, -1720552011, False)
        self.assertIsInstance(deser_true, _FakeTLEnumObject)
        self.assertIsInstance(deser_true, TLRPC.TL_boolTrue)
        self.assertIsNone(TLRPC.Bool.TLdeserialize(None, 0, False))

        created_true = TLRPC.TL_boolTrue()
        self.assertIsInstance(created_true, _FakeTLEnumObject)
        self.assertIsInstance(created_true, TLRPC.TL_boolTrue)
        self.assertIsInstance(created_true, TLRPC.Bool)

        day_theme = TLRPC.TL_baseThemeDay()
        self.assertIs(day_theme, self.TLGen_BaseTheme.baseThemeDay)
        self.assertIsInstance(day_theme, TLRPC.TL_baseThemeDay)
        self.assertIsInstance(day_theme, TLRPC.BaseTheme)
        self.assertNotIsInstance(day_theme, TLRPC.TL_baseThemeNight)
        self.assertIsInstance(day_theme, (TLRPC.TL_baseThemeDay, TLRPC.TL_baseThemeNight))
        self.assertTrue(issubclass(TLRPC.TL_baseThemeDay, TLRPC.BaseTheme))
        self.assertTrue(issubclass(self.TLGen_BaseTheme, TLRPC.BaseTheme))
        self.assertFalse(issubclass(TLRPC.TL_baseThemeDay, TLRPC.ReportReason))
        self.assertEqual(TLRPC.BaseTheme.getClass().getName(), "org.telegram.tlgen.TLGen_BaseTheme")
        self.assertIs(TLRPC.BaseTheme.TLdeserialize(None, -69724536, False), self.TLGen_BaseTheme.baseThemeDay)

        self.assertFalse(hasattr(self.TLGen_BaseTheme.baseThemeDay, "constructor"))
        self.assertEqual(TLRPC.TL_baseThemeDay.constructor, -69724536)
        self.assertEqual(TLRPC.TL_boolTrue.constructor, -1720552011)

        self.assertNotIsInstance(None, TLRPC.TL_boolTrue)
        self.assertNotIsInstance("text", TLRPC.Bool)
        self.assertNotIsInstance(123, TLRPC.TL_baseThemeDay)
        with self.assertRaises(TypeError):
            TLRPC.Bool()
        with self.assertRaises(TypeError):
            TLRPC.BaseTheme()
        with self.assertRaises(TypeError):
            issubclass(123, TLRPC.Bool)
        with self.assertRaises(TypeError):
            issubclass(123, TLRPC.BaseTheme)
        with self.assertRaises(TypeError):
            issubclass(123, TLRPC.TL_boolTrue)
        with self.assertRaises(TypeError):
            issubclass(123, TLRPC.TL_baseThemeDay)

    def test_install_lazy_event_hook_aliases_idempotent_and_uninstall(self):
        orig_import = builtins.__import__
        orig_jclass = self.fake_java.jclass

        self.compat.install()
        self.compat.install()
        self.assertIsNot(builtins.__import__, orig_import)
        self.assertIsNot(self.fake_java.jclass, orig_jclass)
        self.assertFalse(self.compat._data_loaded)
        self.assertEqual(self.set_alias_calls, 0)

        self.compat.warn_deprecated_event_hook("plugin_a", "TL_messages_getHistory", False)
        self.compat.warn_deprecated_event_hook("plugin_a", "TL_messages_sendMessage", False)
        self.assertEqual(self.set_alias_calls, 1)
        self.assertIsInstance(self.recorded_encoded, str)
        self.assertEqual(self.recorded_aliases["TLMethod_account_updateStatus"], "updateStatus")
        self.assertEqual(self.recorded_aliases["TLMethod_messages_getHistory"], "TL_messages_getHistory")
        self.assertEqual(self.recorded_aliases["TLGen_Update_updateNewMessage"], "TL_updateNewMessage")
        self.assertEqual(self.recorded_aliases["TLGen_Updates_updates"], "TL_updates")

        self.compat.uninstall()
        self.assertIs(builtins.__import__, orig_import)
        self.assertIs(self.fake_java.jclass, orig_jclass)
        self.assertEqual(self.cleared_aliases, 1)

    def test_build_sdk_generates_compat_data_without_redundant_or_standalone_entries(self):
        build_sdk = _load_build_sdk()

        code = build_sdk.generate_tl_compat_data(OLD_NAMES_PATH)
        ns = {}
        exec(code, ns)
        self.assertEqual(len(ns["OUTER_PACKAGES"]), 23)
        self.assertNotIn("OLD_TO_NEW_EVENT_HOOKS", ns)
        self.assertEqual(ns["ALIASES"]["TLRPC"]["User"], "TLGen_User")
        self.assertEqual(ns["ALIASES"]["TLRPC"]["Bool"], "TLEnumObject<TLGen_Bool>")
        self.assertEqual(ns["ALIASES"]["TL_stars"]["TL_payments_getStarsStatus"], "TLMethod_payments_getStarsStatus")
        self.assertEqual(ns["ALIASES"]["TL_payments"]["getConnectedStarRefBot"], "TLMethod_payments_getConnectedStarRefBot")
        self.assertEqual(ns["ALIASES"]["TL_smsjobs"], {"TL_updateSmsJob": "TLGen_Update_updateSmsJob"})
        self.assertEqual(ns["EVENT_HOOK_ALIASES"]["TLMethod_account_updateStatus"], "updateStatus")
        self.assertEqual(ns["EVENT_HOOK_ALIASES"]["TLMethod_messages_getHistory"], "TL_messages_getHistory")
        self.assertEqual(ns["EVENT_HOOK_ALIASES"]["TLGen_Update_updateNewMessage"], "TL_updateNewMessage")

        with tempfile.TemporaryDirectory() as tmp:
            source, version, beta_node = build_sdk.read_version_module(SRC_DIR / build_sdk.VERSION_MODULE)
            work_dir = Path(tmp) / "work"
            staging_dir = work_dir / "sdk"
            staging_dir.mkdir(parents=True)
            build_sdk.stage(staging_dir, work_dir, build_sdk.stamp_channel(source, beta_node, True), OLD_NAMES_PATH)
            archive_path = work_dir / "sdk.zip"
            build_sdk.write_archive(staging_dir, archive_path)
            with zipfile.ZipFile(archive_path) as zf:
                names = set(zf.namelist())
                self.assertIn("extera_utils/_tl_compat.pyc", names)
                self.assertIn("extera_utils/_tl_compat_data.pyc", names)

    def test_deprecation_warnings_unscoped_proxy_isolation_and_clear_plugin(self):
        self.compat.install()

        plugin_a_globals = {"__name__": "plugin_a", "__file__": "/data/app/files/plugins/plugin_a.py"}
        plugin_b_globals = {"__name__": "ElyxPlugins.plugin_b.main", "__file__": "/data/app/files/plugins/ElyxPlugins/plugin_b/main.py"}

        recorded_logs = []

        class _FakeLogLevel:
            WARNING = 5

        class _FakeLogger:
            def __init__(self, tag):
                self.tag = tag
                self.dispatched = []

            def _dispatch(self, level, msg, location, tb):
                self.dispatched.append((level, msg))

        fake_loggers = {}
        fake_log_utils = types.ModuleType("log_utils")
        fake_log_utils.LogLevel = _FakeLogLevel
        fake_log_utils._plugin_logger = lambda pid: fake_loggers.setdefault(pid, _FakeLogger(f"plugin.{pid}"))
        fake_log_utils._write_logcat = lambda level, tag, msg: recorded_logs.append((level, tag, msg))

        saved_log_utils = sys.modules.get("log_utils")
        sys.modules["log_utils"] = fake_log_utils
        try:
            tlrpc_a = builtins.__import__("org.telegram.tgnet", plugin_a_globals, {}, ("TLRPC",), 0).TLRPC
            tlrpc_b = builtins.__import__("org.telegram.tgnet", plugin_b_globals, {}, ("TLRPC",), 0).TLRPC

            self.assertIs(tlrpc_a.Message, self.TLRPC_Message)
            self.assertIn("Message", tlrpc_a.__dict__)
            self.assertEqual(len(recorded_logs), 0)

            self.assertIs(tlrpc_a.User, self.TLGen_User)
            self.assertIn("User", tlrpc_a.__dict__)
            self.assertIs(tlrpc_a.User, self.TLGen_User)
            self.assertEqual(len(recorded_logs), 1)
            self.assertEqual(recorded_logs[0][1], "plugin.plugin_a")
            self.assertIn("TLRPC.User", recorded_logs[0][2])
            self.assertIn("org.telegram.tlgen.TLGen_User", recorded_logs[0][2])
            self.assertEqual(len(fake_loggers["plugin_a"].dispatched), 1)

            self.assertIs(tlrpc_b.User, self.TLGen_User)
            self.assertEqual(len(recorded_logs), 2)
            self.assertEqual(recorded_logs[1][1], "plugin.plugin_b")

            shared_tlrpc = builtins.__import__("org.telegram.tgnet", {"__name__": "client_utils"}, {}, ("TLRPC",), 0).TLRPC
            self.assertIs(shared_tlrpc.Message, self.TLRPC_Message)
            self.assertIn("Message", shared_tlrpc.__dict__)

            plugin_c_ns = {"__name__": "plugin_c", "__file__": "/data/app/files/plugins/plugin_c.py", "shared_tlrpc": shared_tlrpc}
            plugin_d_ns = {"__name__": "plugin_d", "__file__": "/data/app/files/plugins/plugin_d.py", "shared_tlrpc": shared_tlrpc}
            exec(compile("val = shared_tlrpc.Chat", "/data/app/files/plugins/plugin_c.py", "exec"), plugin_c_ns)
            self.assertIs(plugin_c_ns["val"], self.TLGen_Chat)
            self.assertNotIn("Chat", shared_tlrpc.__dict__)
            exec(compile("val = shared_tlrpc.Chat", "/data/app/files/plugins/plugin_d.py", "exec"), plugin_d_ns)
            self.assertIs(plugin_d_ns["val"], self.TLGen_Chat)
            self.assertEqual(len(recorded_logs), 4)
            self.assertEqual(recorded_logs[2][1], "plugin.plugin_c")
            self.assertEqual(recorded_logs[3][1], "plugin.plugin_d")

            _ = tlrpc_a.TL_boolTrue
            self.assertEqual(len(recorded_logs), 5)
            self.assertIn("TLGen_Bool.boolTrue.is(res)", recorded_logs[4][2])

            self.compat.warn_deprecated_event_hook("plugin_a", "TL_messages_getHistory", False)
            self.compat.warn_deprecated_event_hook("plugin_a", "TL_messages_getHistory", False)
            self.assertEqual(len(recorded_logs), 6)
            self.assertIn("TLMethod_messages_getHistory", recorded_logs[5][2])

            self.compat.warn_deprecated_event_hook("plugin_a", "checkUsername", False)
            self.assertEqual(len(recorded_logs), 7)
            self.assertIn("TLMethod_account_checkUsername", recorded_logs[6][2])
            self.assertIn("TLMethod_bots_checkUsername", recorded_logs[6][2])

            self.compat.warn_deprecated_event_hook("plugin_a", "TL_update", True)
            self.assertEqual(len(recorded_logs), 8)

            self.compat.warn_deprecated_event_hook("plugin_a", "TL_messages_sendMessage", False)
            self.compat.warn_deprecated_event_hook("plugin_a", "TLMethod_messages_getHistory", False)
            self.compat.warn_deprecated_event_hook("plugin_a", "TLGen_Update_", True)
            self.compat.warn_deprecated_event_hook("plugin_a", "messages_", True)
            self.assertEqual(len(recorded_logs), 8)

            deps = self.compat.get_deprecations()
            self.assertIn("plugin_a", deps)
            self.assertIn("plugin_b", deps)
            self.assertEqual(
                dict(deps["plugin_a"])["TLRPC.User"],
                "org.telegram.tlgen.TLGen_User",
            )

            self.compat.clear_plugin("plugin_a")
            self.assertNotIn("plugin_a", self.compat.get_deprecations())
            self.assertIn("plugin_b", self.compat.get_deprecations())

            tlrpc_a2 = builtins.__import__("org.telegram.tgnet", plugin_a_globals, {}, ("TLRPC",), 0).TLRPC
            self.assertIsNot(tlrpc_a2, tlrpc_a)
            self.assertIs(tlrpc_a2.User, self.TLGen_User)
            self.assertEqual(len(recorded_logs), 9)

            sys.modules["log_utils"] = None
            self.compat.clear_plugin("plugin_a")
            with warnings.catch_warnings(record=True) as caught:
                warnings.simplefilter("always", DeprecationWarning)
                tlrpc_a3 = builtins.__import__("org.telegram.tgnet", plugin_a_globals, {}, ("TLRPC",), 0).TLRPC
                _ = tlrpc_a3.User
                self.assertEqual(len(caught), 1)
                self.assertIn("TLRPC.User", str(caught[0].message))
        finally:
            if saved_log_utils is None:
                sys.modules.pop("log_utils", None)
            else:
                sys.modules["log_utils"] = saved_log_utils

    def test_base_plugin_cleanup_preserves_deprecations_and_release_plugin_clears(self):
        import stubs

        self.compat.install()
        plugin_globals = {"__name__": "plugin_life", "__file__": "/data/app/files/plugins/plugin_life.py"}
        tlrpc = builtins.__import__("org.telegram.tgnet", plugin_globals, {}, ("TLRPC",), 0).TLRPC
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", DeprecationWarning)
            _ = tlrpc.User
        self.assertIn("plugin_life", self.compat.get_deprecations())

        stubbed = {
            "_sdk_version",
            "android_utils",
            "extera_utils.lifecycle",
            "file_utils",
            "intents",
            "log_utils",
            "plugin_settings",
        }
        finder = stubs.StubFinder(stubbed)
        saved = {name: sys.modules.get(name) for name in stubbed}
        for name in stubbed:
            sys.modules.pop(name, None)
        sys.meta_path.insert(0, finder)
        try:
            spec = importlib.util.spec_from_file_location("_test_bp_cleanup", SRC_DIR / "base_plugin.py")
            bp_mod = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(bp_mod)
            bp_mod.BasePlugin._cleanup("plugin_life")
        finally:
            sys.meta_path.remove(finder)
            for name, prev in saved.items():
                if prev is None:
                    sys.modules.pop(name, None)
                else:
                    sys.modules[name] = prev

        self.assertIn("plugin_life", self.compat.get_deprecations())

        import gc

        java_obj = _make_java_class("java.lang.Object")
        self.classes["java.lang.Object"] = java_obj
        self.classes["com.chaquo.python.PyObject"] = _make_java_class("com.chaquo.python.PyObject")
        self.classes["org.telegram.messenger.Utilities"] = _make_java_class(
            "org.telegram.messenger.Utilities",
            attrs={"Callback3Return": object},
        )
        self.classes["java.lang.reflect.Field"] = _make_java_class(
            "java.lang.reflect.Field",
            attrs={"getMethod": staticmethod(lambda *args: None)},
        )
        self.classes["java.lang.reflect.Field"]._java_class_obj.getMethod = lambda *args: None
        self.fake_java.dynamic_proxy = lambda base: type("DynProxy", (), {})
        self.fake_java.jarray = lambda item: list
        self.fake_java.jvoid = object()

        fake_java_lang = types.ModuleType("java.lang")
        fake_java_lang.__path__ = []
        for prim_name in ("Boolean", "Byte", "Character", "Double", "Float", "Integer", "Long", "Short", "Void"):
            setattr(fake_java_lang, prim_name, types.SimpleNamespace(TYPE=prim_name.lower()))
        fake_java_lang.System = types.SimpleNamespace(arraycopy=lambda *args: None)
        fake_java_lang.Object = java_obj

        classes_stubbed = {
            "_sdk_version",
            "com.exteragram.messenger.plugins.utils",
            "java.lang.ref",
            "java.lang.reflect",
            "java.util",
            "org.telegram.messenger",
        }
        classes_finder = stubs.StubFinder(classes_stubbed)
        saved_classes = {name: sys.modules.get(name) for name in classes_stubbed | {"java.lang"}}
        for name in classes_stubbed:
            sys.modules.pop(name, None)
        sys.modules["java.lang"] = fake_java_lang
        sys.meta_path.insert(0, classes_finder)
        classes_mod = None
        try:
            spec = importlib.util.spec_from_file_location("_test_real_classes", SRC_DIR / "extera_utils" / "classes.py")
            classes_mod = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(classes_mod)
            classes_mod.release_plugin("plugin_life")
        finally:
            if classes_mod is not None and getattr(classes_mod, "_on_gc", None) in gc.callbacks:
                gc.callbacks.remove(classes_mod._on_gc)
            sys.meta_path.remove(classes_finder)
            for name, prev in saved_classes.items():
                if prev is None:
                    sys.modules.pop(name, None)
                else:
                    sys.modules[name] = prev

        self.assertNotIn("plugin_life", self.compat.get_deprecations())

    def test_hook_utils_class_for_name_gating_and_slash_array_normalization(self):
        for_name_calls = []

        class _FakeJavaLangClass:
            @staticmethod
            def forName(name, init, loader):
                for_name_calls.append(name)
                return f"ForName<{name}>"

        class _FakeAppLoader:
            class applicationContext:
                @staticmethod
                def getClassLoader():
                    return "loader"

        class _FakeArray:
            @staticmethod
            def newInstance(cls, length):
                return types.SimpleNamespace(getClass=lambda: f"Array<{cls}>")

        self.classes["java.lang.Object"] = _make_java_class("java.lang.Object")
        self.classes["java.lang.Class"] = _FakeJavaLangClass
        self.classes["org.telegram.messenger.ApplicationLoader"] = _FakeAppLoader
        self.classes["java.lang.reflect.Array"] = _FakeArray

        saved_android = sys.modules.get("android_utils")
        fake_android = types.ModuleType("android_utils")
        fake_android.log = lambda msg: None
        sys.modules["android_utils"] = fake_android
        try:
            spec = importlib.util.spec_from_file_location("_test_real_hook_utils", SRC_DIR / "hook_utils.py")
            hook_utils = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(hook_utils)

            self.compat.uninstall()
            res_uninstalled = hook_utils._class_for_name("org.telegram.tgnet.TLRPC$User")
            self.assertEqual(res_uninstalled, "ForName<org.telegram.tgnet.TLRPC$User>")
            self.assertEqual(for_name_calls[-1], "org.telegram.tgnet.TLRPC$User")

            self.compat.install()
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", DeprecationWarning)
                res_installed = hook_utils._class_for_name("org.telegram.tgnet.TLRPC$User")
                self.assertEqual(res_installed, "ForName<org.telegram.tlgen.TLGen_User>")
                res_slash_arr = hook_utils._class_for_name("[Lorg/telegram/tgnet/TLRPC$User;")
                self.assertEqual(res_slash_arr, "ForName<[Lorg.telegram.tlgen.TLGen_User;>")
        finally:
            if saved_android is None:
                sys.modules.pop("android_utils", None)
            else:
                sys.modules["android_utils"] = saved_android


if __name__ == "__main__":
    unittest.main()
