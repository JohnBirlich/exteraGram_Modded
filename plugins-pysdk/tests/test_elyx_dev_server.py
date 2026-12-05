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

import base64
import json
import shutil
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

import stubs

stubs.install(
    "_sdk_version",
    "android_utils",
    "base_plugin",
    "client_utils",
    "hook_utils",
    "log_utils",
)
stubs.install_missing("PIL", "requests", "yaml", "packaging")

import dev_server  # noqa: E402
import elyxcore._dev_server as elyx_dev_server_module  # noqa: E402

DevServer = dev_server.DevServer
ElyxDevServer = elyx_dev_server_module.ElyxDevServer


class DevServerUtf8BufferTest(unittest.TestCase):
    def test_split_multibyte_utf8_json_is_preserved_across_chunks(self):
        received = []
        original_process = DevServer.__dict__["_process_command"]
        DevServer._process_command = classmethod(lambda cls, cmd, sock: received.append(cmd))
        self.addCleanup(setattr, DevServer, "_process_command", original_process)

        payload = json.dumps({"@": "ping", "#": 1, "text": "Привет 🚀"}).encode("utf-8")
        # Split right inside the 4-byte emoji UTF-8 sequence.
        split_at = len(payload) - 4
        remainder = DevServer._process_buffer(payload[:split_at], None)
        self.assertEqual(received, [])
        remainder = DevServer._process_buffer(remainder + payload[split_at:], None)
        self.assertEqual(remainder, b"")
        self.assertEqual(received, [{"@": "ping", "#": 1, "text": "Привет 🚀"}])


class ElyxDevServerTest(unittest.TestCase):
    def setUp(self):
        self.root = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.root, True)
        self.plugin_dir = self.root / "plugin_demo"
        self.plugin_dir.mkdir(parents=True)
        self.outside_file = self.root / "secret.txt"
        self.outside_file.write_text("keep", encoding="utf-8")

        class FakeElyxPlugin:
            instances_by_id = {"demo": SimpleNamespace(dir_path=str(self.plugin_dir))}

            def __init__(self, dir_path):
                self.dir_path = dir_path

            def init(self):
                pass

        class FakeElyxEngine:
            instance = SimpleNamespace(
                unloadPlugin=lambda pid: None,
                loadPlugin=lambda pid, path, callback=None: callback(None) if callback else None,
            )

        original_getter = elyx_dev_server_module._get_plugin_types
        elyx_dev_server_module._get_plugin_types = lambda: (FakeElyxEngine, FakeElyxPlugin)
        self.addCleanup(setattr, elyx_dev_server_module, "_get_plugin_types", original_getter)

    def test_created_modified_and_moved_write_files_not_directories(self):
        results = []
        ElyxDevServer._handle_elyx_changes(
            {
                "plugin_id": "demo",
                "changes": [
                    {
                        "#": "created",
                        "path": "sub/a.py",
                        "content": base64.b64encode(b"x = 1\n").decode(),
                    },
                    {
                        "#": "modified",
                        "path": "sub/b.py",
                        "content": base64.b64encode(b"y = 2\n").decode(),
                    },
                    {
                        "#": "moved",
                        "path": "sub/a.py",
                        "dest_path": "nested/c.py",
                    },
                ],
            },
            on_complete=results.append,
        )
        self.assertEqual(len(results), 1)
        self.assertTrue(results[0]["success"], results[0])
        self.assertTrue((self.plugin_dir / "sub" / "b.py").is_file())
        self.assertEqual((self.plugin_dir / "sub" / "b.py").read_bytes(), b"y = 2\n")
        self.assertFalse((self.plugin_dir / "sub" / "a.py").exists())
        self.assertTrue((self.plugin_dir / "nested" / "c.py").is_file())
        self.assertEqual((self.plugin_dir / "nested" / "c.py").read_bytes(), b"x = 1\n")

    def test_path_traversal_is_rejected_for_all_operations(self):
        results = []
        ElyxDevServer._handle_elyx_changes(
            {
                "plugin_id": "demo",
                "changes": [
                    {"#": "deleted", "path": "../secret.txt", "is_directory": False},
                    {"#": "created", "path": "../pwn.txt", "content": base64.b64encode(b"x").decode()},
                    {"#": "modified", "path": "/tmp/evil.txt", "content": base64.b64encode(b"x").decode()},
                    {"#": "moved", "path": "main.py", "dest_path": "../escaped.txt"},
                ],
            },
            on_complete=results.append,
        )
        self.assertEqual(len(results), 1)
        self.assertFalse(results[0]["success"])
        self.assertEqual(len(results[0]["errors"]), 4)
        self.assertEqual(self.outside_file.read_text(encoding="utf-8"), "keep")
        self.assertFalse((self.root / "pwn.txt").exists())
        self.assertFalse((self.root / "escaped.txt").exists())

    def test_compare_folder_does_not_duplicate_subdirectories_or_pycache(self):
        (self.plugin_dir / "pkg" / "deep").mkdir(parents=True)
        (self.plugin_dir / "pkg" / "deep" / "mod.py").write_text("pass\n", encoding="utf-8")
        (self.plugin_dir / "pkg" / "__pycache__").mkdir(parents=True)
        (self.plugin_dir / "pkg" / "__pycache__" / "mod.cpython-311.pyc").write_bytes(b"pyc")

        results = []
        ElyxDevServer._handle_elyx_compare_folder(
            {"plugin_id": "demo", "data": {}},
            on_complete=results.append,
        )
        self.assertEqual(len(results), 1)
        self.assertEqual(results[0].get("deleted"), ["pkg/deep/mod.py"])


if __name__ == "__main__":
    unittest.main()
