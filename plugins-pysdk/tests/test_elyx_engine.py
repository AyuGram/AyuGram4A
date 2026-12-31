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
import os
import shutil
import sys
import tempfile
import types
import unittest
import zipfile
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

import stubs

stubs.install("_sdk_version", "android_utils", "base_plugin", "log_utils", "plugin_settings", "extera_utils.classes")

import extera_utils.classes as classes_stub  # noqa: E402
classes_stub.java_subclass = lambda *args, **kwargs: (lambda cls: cls)
classes_stub.joverride = lambda *args, **kwargs: (lambda fn: fn)

import elyxcore._plugin_engine as engine_module  # noqa: E402


class FakeJavaFile:
    def __init__(self, *parts):
        if len(parts) == 1:
            self._path = Path(str(parts[0]))
        elif len(parts) == 2:
            parent = parts[0]._path if isinstance(parts[0], FakeJavaFile) else Path(str(parts[0]))
            self._path = parent / str(parts[1])
        else:
            raise TypeError(parts)

    def exists(self) -> bool:
        return self._path.exists()

    def mkdirs(self) -> bool:
        self._path.mkdir(parents=True, exist_ok=True)
        return True

    def getAbsolutePath(self) -> str:
        return str(self._path)

    def __str__(self) -> str:
        return str(self._path)

    def renameTo(self, dest: "FakeJavaFile") -> bool:
        try:
            self._path.rename(dest._path)
            return True
        except OSError:
            return False


class ElyxEngineFixesTest(unittest.TestCase):
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.root, True)
        self.plugins_dir = self.root / "plugins"
        self.elyx_dir = self.plugins_dir / "ElyxPlugins"
        self.elyx_dir.mkdir(parents=True)

        self.prefs_map = {}
        prefs_editor = MagicMock()

        def put_bool(k, v):
            self.prefs_map[k] = v
            return prefs_editor

        prefs_editor.putBoolean.side_effect = put_bool
        prefs_editor.apply.return_value = None

        self.prefs = MagicMock()
        self.prefs.getBoolean.side_effect = lambda k, d=False: self.prefs_map.get(k, d)
        self.prefs.edit.return_value = prefs_editor

        self.py_engine = MagicMock()
        self.pc = MagicMock()
        self.pc.pluginsDir = FakeJavaFile(self.plugins_dir)
        self.pc.preferences = self.prefs
        self.pc.plugins = {}

        class FakeArchivePlugin:
            def __init__(self, plzip, metainfo):
                self.is_archive = True
                self.plzip = plzip
                self.instances = {}
                self.instances_by_id = {}
                self._metainfo = metainfo

            def get_metainfo(self):
                return self._metainfo

        self._FakeArchivePlugin = FakeArchivePlugin

    def _new_engine(self):
        with patch.object(engine_module, "PluginsController") as pc_cls:
            pc_cls.getInstance.return_value = self.pc
            pc_cls.getEngines.return_value = {"python": self.py_engine}
            eng = engine_module.ElyxEngine()
        eng.inited = True
        eng._plugins_dir = FakeJavaFile(self.elyx_dir)
        return eng

    def test_remove_pycache_single_walk(self):
        cur = self.root / "tree"
        for sub in ("a", "b", "c", "d", "e", "f"):
            cur = cur / sub
        (cur / "__pycache__").mkdir(parents=True)
        (cur / "__pycache__" / "mod.pyc").write_bytes(b"pyc")

        orig_walk = os.walk
        visits = 0

        def counting_walk(*args, **kwargs):
            nonlocal visits
            for item in orig_walk(*args, **kwargs):
                visits += 1
                yield item

        with patch.object(engine_module.os, "walk", side_effect=counting_walk):
            engine_module.ElyxEngine.remove_pycache(str(self.root / "tree"))

        self.assertEqual(visits, 7)
        self.assertFalse((cur / "__pycache__").exists())

    def test_notify_plugins_changed_calls_controller(self):
        with patch.object(engine_module, "PluginsController") as pc_cls:
            pc_cls.getInstance.return_value = self.pc
            engine_module.ElyxEngine.notify_plugins_changed()
        self.pc.notifyPluginsChanged.assert_called_once_with()

    def test_init_and_load_plugins_invoke_callback_on_failure(self):
        eng = self._new_engine()
        eng.inited = False
        eng._ElyxEngine__ih = MagicMock(side_effect=RuntimeError("ih_boom"))
        cb_calls = []
        with patch.object(engine_module, "plugin_settings") as ps_mod, \
             patch.object(engine_module, "AndroidUtilities") as au_mod, \
             patch.object(engine_module, "Runnable", side_effect=lambda fn: fn):
            au_mod.runOnUIThread.side_effect = lambda r: r()
            ps_mod.get_setting.return_value = False
            eng.init(lambda: cb_calls.append("init"))
        self.assertEqual(cb_calls, ["init"])

        eng2 = self._new_engine()
        eng2._plugins_dir = FakeJavaFile(self.root / "missing_elyx")
        load_calls = []
        with patch.object(engine_module, "run_on_queue", side_effect=lambda fn: fn()), \
             patch.object(engine_module, "AndroidUtilities") as au_mod, \
             patch.object(engine_module, "Runnable", side_effect=lambda fn: fn):
            au_mod.runOnUIThread.side_effect = lambda r: r()
            eng2.loadPlugins(lambda: load_calls.append("load"))
        self.assertEqual(load_calls, ["load"])

    def test_rollback_restores_py_file_and_settings_on_elyx_update_failure(self):
        eng = self._new_engine()
        self.prefs_map["plugin_enabled_probe"] = True
        self.pc.getPluginEngine.return_value = self.py_engine
        self.py_engine.prepareReplace.return_value = True

        archive_path = self.root / "probe.elyx"
        with zipfile.ZipFile(archive_path, "w") as zf:
            zf.writestr("main.py", "raise RuntimeError('boom')\n")

        plzip = zipfile.ZipFile(archive_path, "r")
        fake_pl = self._FakeArchivePlugin(plzip, {"id": "probe", "name": "Probe"})
        errors = []
        with patch.object(engine_module, "PluginsController") as pc_cls, \
             patch.object(engine_module, "File", FakeJavaFile), \
             patch.object(engine_module, "ElyxPlugin", side_effect=RuntimeError("bad_elyx")), \
             patch.object(engine_module, "Runnable", side_effect=lambda fn: SimpleNamespace(run=fn)), \
             patch.object(engine_module, "AndroidUtilities") as au_mod:
            au_mod.runOnUIThread.side_effect = lambda r: r.run()
            pc_cls.getInstance.return_value = self.pc
            pc_cls.getEngines.return_value = {"python": self.py_engine}
            pc_cls.isPluginEngineAvailable.return_value = True
            pc_cls.runOnPluginsQueue.side_effect = lambda r: r.run()
            eng.load_from_archive(fake_pl, True, on_error=lambda e: errors.append(e))

        self.assertEqual(len(errors), 1)
        self.assertFalse((self.elyx_dir / "probe").exists())
        self.py_engine.prepareReplace.assert_called_once_with("probe")
        self.py_engine.rollbackReplace.assert_called_once_with("probe", True)
        self.py_engine.commitReplace.assert_not_called()
        self.pc.clearPluginSettingsPreferences.assert_not_called()

    def test_failed_dir_backup_aborts_without_extracting_or_deleting_old_dir(self):
        import elyxcore._plugin as plugin_module

        eng = self._new_engine()
        old_dir = self.elyx_dir / "probe_dir"
        old_dir.mkdir(parents=True)
        (old_dir / "keep.txt").write_text("keep")

        archive_path = self.root / "probe_dir.elyx"
        with zipfile.ZipFile(archive_path, "w") as zf:
            zf.writestr("main.py", "print('new')\n")

        class FailingDirFile(FakeJavaFile):
            def renameTo(self, dest):
                return False

        plzip = zipfile.ZipFile(archive_path, "r")
        fake_pl = self._FakeArchivePlugin(plzip, {"id": "probe_dir", "name": "ProbeDir"})
        errors = []
        eng.loadPlugin = MagicMock()
        with patch.object(engine_module, "PluginsController") as pc_cls, \
             patch.object(plugin_module, "PluginsController") as plugin_pc_cls, \
             patch.object(engine_module, "File", FailingDirFile), \
             patch.object(engine_module, "Runnable", side_effect=lambda fn: SimpleNamespace(run=fn)), \
             patch.object(engine_module, "AndroidUtilities") as au_mod:
            au_mod.runOnUIThread.side_effect = lambda r: r.run()
            pc_cls.getInstance.return_value = self.pc
            plugin_pc_cls.getInstance.return_value = self.pc
            pc_cls.isPluginEngineAvailable.return_value = True
            pc_cls.runOnPluginsQueue.side_effect = lambda r: r.run()
            eng.load_from_archive(fake_pl, False, on_error=lambda e: errors.append(e))

        self.assertEqual(len(errors), 1)
        self.assertTrue((old_dir / "keep.txt").exists())
        self.assertFalse((old_dir / "main.py").exists())
        self.pc.clearPluginSettingsPreferences.assert_not_called()

    def test_load_plugins_appends_elyx_dir_once_and_shutdown_removes_it(self):
        saved_path = list(sys.path)
        self.addCleanup(sys.path.__setitem__, slice(None), saved_path)

        eng = self._new_engine()
        with patch.object(engine_module, "run_on_queue", side_effect=lambda fn: fn()), \
             patch.object(engine_module, "AndroidUtilities") as au_mod, \
             patch.object(engine_module, "Runnable", side_effect=lambda fn: fn), \
             patch.object(engine_module, "PluginsController") as pc_cls:
            au_mod.runOnUIThread.side_effect = lambda r: r()
            pc_cls.getInstance.return_value = self.pc
            eng.loadPlugins(None)
            eng.loadPlugins(None)

        self.assertEqual(sys.path.count(str(self.elyx_dir)), 1)
        self.assertEqual(sys.path[-1], str(self.elyx_dir))

        eng.shutdown(None)
        self.assertNotIn(str(self.elyx_dir), sys.path)
        self.assertNotIn(str(self.elyx_dir), sys.path_importer_cache)

    def test_delete_plugin_evicts_bare_modules_and_clears_find_spec(self):
        saved_path = list(sys.path)
        self.addCleanup(sys.path.__setitem__, slice(None), saved_path)

        import elyxcore._importer as importer_module
        import elyxcore._plugin as plugin_module

        eng = self._new_engine()
        sys.path.append(str(self.elyx_dir))

        ns_id = "elyx_ns_probe"
        ns_dir = self.elyx_dir / ns_id
        ns_dir.mkdir()
        (ns_dir / "main.py").write_text("X = 1\n")

        pkg_id = "elyx_pkg_probe"
        pkg_dir = self.elyx_dir / pkg_id
        pkg_dir.mkdir()
        (pkg_dir / "__init__.py").write_text("VALUE = 1\n")
        (pkg_dir / "sub.py").write_text("SUB = 2\n")

        foreign_id = "elyx_foreign_probe"
        foreign_file = self.plugins_dir / f"{foreign_id}.py"
        foreign_file.write_text("OK = True\n")
        foreign_mod = types.ModuleType(foreign_id)
        foreign_mod.__file__ = str(foreign_file)
        sys.modules[foreign_id] = foreign_mod
        self.addCleanup(sys.modules.pop, foreign_id, None)

        ns_mod = importlib.import_module(ns_id)
        pkg_mod = importlib.import_module(pkg_id)
        sub_mod = importlib.import_module(f"{pkg_id}.sub")
        self.addCleanup(sys.modules.pop, ns_id, None)
        self.addCleanup(sys.modules.pop, pkg_id, None)
        self.addCleanup(sys.modules.pop, f"{pkg_id}.sub", None)
        self.assertIsNotNone(ns_mod)
        self.assertIsNotNone(pkg_mod)
        self.assertIsNotNone(sub_mod)
        self.assertIsNotNone(importlib.util.find_spec(ns_id))
        self.assertIsNotNone(importlib.util.find_spec(pkg_id))

        plugins_map = MagicMock()
        plugins_map.get.return_value = None
        self.pc.plugins = plugins_map

        with patch.object(engine_module, "PluginsController") as pc_cls, \
             patch.object(plugin_module, "PluginsController") as plugin_pc_cls, \
             patch.object(engine_module, "PipController") as pip_cls, \
             patch.object(engine_module, "AndroidUtilities") as au_mod, \
             patch.object(engine_module, "Runnable", side_effect=lambda fn: fn):
            pc_cls.getInstance.return_value = self.pc
            plugin_pc_cls.getInstance.return_value = self.pc
            pc_cls.isPluginPinned.return_value = False
            pip_cls.INSTANCE.uninstallDependencies.return_value = None
            au_mod.runOnUIThread.side_effect = lambda r: r()

            eng.deletePlugin(ns_id, None)
            eng.deletePlugin(pkg_id, None)
            importer_module.importer.unload_plugin(foreign_id)

        self.assertFalse(ns_dir.exists())
        self.assertFalse(pkg_dir.exists())
        self.assertNotIn(ns_id, sys.modules)
        self.assertNotIn(pkg_id, sys.modules)
        self.assertNotIn(f"{pkg_id}.sub", sys.modules)
        self.assertIsNone(importlib.util.find_spec(ns_id))
        self.assertIsNone(importlib.util.find_spec(pkg_id))
        self.assertIs(sys.modules.get(foreign_id), foreign_mod)

    def test_owns_module_path_matches_only_own_elyx_plugin_and_wheels(self):
        import elyxcore._plugin as plugin_module

        eng = self._new_engine()
        tweaklet_dir = self.elyx_dir / "tweaklet"
        tweaklet_dir.mkdir()
        (tweaklet_dir / "metainfo.yaml").write_text("id: tweaklet\nname: Tweaklet\n")
        (tweaklet_dir / "__init__.py").write_text("")

        other_dir = self.elyx_dir / "other"
        other_dir.mkdir()
        (other_dir / "metainfo.yaml").write_text("id: other\nname: Other\n")

        archives_dir = self.elyx_dir / "archives"
        archives_dir.mkdir()

        own_wheel = self.plugins_dir / "elyx_local_libs" / "tweaklet" / "dep-1.0" / "tweaklet.py"
        own_wheel.parent.mkdir(parents=True)
        own_wheel.write_text("")

        other_wheel = self.plugins_dir / "elyx_local_libs" / "other" / "dep-1.0" / "tweaklet.py"
        other_wheel.parent.mkdir(parents=True)
        other_wheel.write_text("")

        with patch.object(engine_module, "PluginsController") as pc_cls, \
             patch.object(plugin_module, "PluginsController") as plugin_pc_cls:
            pc_cls.getInstance.return_value = self.pc
            plugin_pc_cls.getInstance.return_value = self.pc

            self.assertTrue(eng.ownsModulePath("tweaklet", str(tweaklet_dir)))
            self.assertTrue(eng.ownsModulePath("tweaklet", str(tweaklet_dir / "__init__.py")))
            self.assertTrue(eng.ownsModulePath("tweaklet", str(own_wheel)))
            self.assertFalse(eng.ownsModulePath("tweaklet", str(other_dir)))
            self.assertFalse(eng.ownsModulePath("tweaklet", str(other_wheel)))
            self.assertFalse(eng.ownsModulePath("tweaklet", str(self.plugins_dir / "tweaklet.py")))
            self.assertFalse(eng.ownsModulePath("archives", str(archives_dir)))

    def test_replace_prepare_commit_and_rollback(self):
        saved_path = list(sys.path)
        self.addCleanup(sys.path.__setitem__, slice(None), saved_path)

        import elyxcore._plugin as plugin_module

        eng = self._new_engine()
        sys.path.append(str(self.elyx_dir))

        pid = "elyx_migrate_probe"
        plugin_dir = self.elyx_dir / pid
        plugin_dir.mkdir()
        (plugin_dir / "metainfo.yaml").write_text(f"id: {pid}\nname: Probe\n")
        (plugin_dir / "__init__.py").write_text("V = 1\n")

        wheel_root = self.plugins_dir / "elyx_local_libs" / pid / "w-1.0"
        wheel_root.mkdir(parents=True)
        (wheel_root / "wdep.py").write_text("W = 1\n")
        sys.path.insert(0, str(wheel_root))

        importlib.import_module(pid)
        importlib.import_module("wdep")
        self.addCleanup(sys.modules.pop, pid, None)
        self.addCleanup(sys.modules.pop, "wdep", None)
        self.assertIsNotNone(importlib.util.find_spec(pid))

        eng.loadPlugin = MagicMock()
        with patch.object(engine_module, "PluginsController") as pc_cls, \
             patch.object(plugin_module, "PluginsController") as plugin_pc_cls, \
             patch.object(engine_module, "File", FakeJavaFile):
            pc_cls.getInstance.return_value = self.pc
            plugin_pc_cls.getInstance.return_value = self.pc

            self.assertTrue(eng.prepareReplace(pid))
            self.assertFalse(plugin_dir.exists())
            self.assertTrue((self.plugins_dir / f".elyx_backup_{pid}").is_dir())
            self.assertNotIn(pid, sys.modules)
            self.assertNotIn("wdep", sys.modules)
            self.assertNotIn(str(wheel_root), sys.path)
            self.assertIsNone(importlib.util.find_spec(pid))

            eng.rollbackReplace(pid, True)
            self.assertTrue((plugin_dir / "__init__.py").is_file())
            self.assertFalse((self.plugins_dir / f".elyx_backup_{pid}").exists())
            self.assertTrue(self.prefs_map.get(f"plugin_enabled_{pid}"))
            eng.loadPlugin.assert_called_once_with(pid, str(plugin_dir), True)
            self.pc.clearPluginSettingsPreferences.assert_not_called()

            self.assertTrue(eng.prepareReplace(pid))
            plugin_dir.mkdir()
            eng.commitReplace(pid)
            self.assertFalse((self.plugins_dir / f".elyx_backup_{pid}").exists())
            self.assertTrue((self.plugins_dir / "elyx_local_libs" / pid).exists())

            self.assertTrue(eng.prepareReplace(pid))
            eng.commitReplace(pid)
            self.assertFalse((self.plugins_dir / f".elyx_backup_{pid}").exists())
            self.assertFalse((self.plugins_dir / "elyx_local_libs" / pid).exists())
            self.pc.clearPluginSettingsPreferences.assert_not_called()
