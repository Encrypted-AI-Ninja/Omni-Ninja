"""Run with: python -m unittest (in this folder, with the packages of requirements.txt)."""

import asyncio
import json
import os
import socket
import stat
import subprocess
import sys
import tempfile
import threading
import time
import unittest
import urllib.error
import urllib.request
from pathlib import Path

import httpx2
from mcp import Client, StdioServerParameters
from mcp.client.streamable_http import streamable_http_client

import server
from server import Book, DictionaryError, DictionaryFile

HERE = Path(__file__).parent
SERVER = str(HERE / "server.py")
TOKEN = "a-token-for-the-tests-only-123"
NOW = 1_800_000_000_000


class WithFile(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.path = self.folder / "living_voice_dictionary.json"
        self.path.write_text((HERE / "test_dictionary.json").read_text(encoding="utf-8"), encoding="utf-8")
        self.file = DictionaryFile(self.path, clock=lambda: NOW / 1000)

    def saved(self):
        return json.loads(self.path.read_text(encoding="utf-8"))


class WordsTest(WithFile):
    def test_the_phone_and_the_computer_read_the_same_file_in_the_same_way(self):
        data = self.saved()
        book = self.file.read()
        self.assertEqual(data["test_ids"], {one["heard"]: key for key, one in book.entries.items()})
        for heard, right in data["test_sentences"].items():
            self.assertEqual(right, server.fix(book, heard)[0])

    def test_it_says_what_it_has_changed(self):
        text, changes = server.fix(self.file.read(), "Cal vara, cal varas and ninja sick")
        self.assertEqual("Kalvara, cal varas and Ninja Seek", text)
        self.assertEqual([{"heard": "Cal vara", "meant": "Kalvara"}, {"heard": "ninja sick", "meant": "Ninja Seek"}], changes)

    def test_nothing_is_put_in_twice(self):
        book = Book({"entries": [{"heard": "sugar", "meant": "sugar taint", "anywhere": True, "typed": True}]}, NOW)
        self.assertEqual("sugar taint and sugar taint", server.fix(book, "sugar and sugar taint")[0])

    def test_noise_is_named_and_stays(self):
        self.assertEqual(["Get on the ground!"], server.find_noise(self.file.read(), "I need hay. Get on the ground! Stop resisting. Get on the ground floor."))


class FileTest(WithFile):
    def test_a_change_keeps_everything_else(self):
        before = self.file.read()
        self.file.change(lambda book: None)
        after = self.file.read()
        self.assertEqual((before.entries, before.noise, before.gone), (after.entries, after.noise, after.gone))
        self.assertEqual(["living_voice_dictionary.json"], os.listdir(self.folder))

    def test_a_missing_file_is_an_empty_dictionary(self):
        self.path.unlink()
        self.assertEqual({}, self.file.read().entries)
        self.assertEqual([], os.listdir(self.folder))

    def test_damaged_and_foreign_files_are_left_alone(self):
        for text in ("", "{", "[]", '{"entries": []}', '{"format": "living_voice_dictionary"}', '{"format": "living_voice_dictionary", "version": 2}', "[" * 100_000):
            self.path.write_text(text, encoding="utf-8")
            with self.assertRaises(DictionaryError):
                self.file.change(lambda book: None)
            self.assertEqual(text, self.path.read_text(encoding="utf-8"))

    def test_bad_entries_are_left_out(self):
        book = Book({"entries": [1, {}, {"heard": 5, "meant": "x"}, {"heard": "...", "meant": "x"}, {"heard": "a b c d e f g h i", "meant": "x"}, {"heard": "ok", "meant": "x" * 300},
                                 {"heard": " The  SPIRAL! ", "meant": "the\u0000\n squirrel\u200b", "by_hand": -3, "undone": 10**30, "changed": 10**30, "anywhere": "true"}],
                     "noise": "no", "gone": [{"id": "../../etc", "changed": 1}]}, NOW)
        (one,) = book.entries.values()
        self.assertEqual(("the spiral", "the squirrel", 0, 100_000, NOW, False), tuple(one[name] for name in ("heard", "meant", "by_hand", "undone", "changed", "anywhere")))
        self.assertEqual({}, book.gone)

    def test_only_a_json_file_in_a_folder_that_exists_is_accepted(self):
        for path in (self.folder, self.folder / "secrets.txt", self.folder / "nowhere" / "a.json"):
            with self.assertRaises(DictionaryError):
                DictionaryFile(path)

    def test_many_writers_do_not_lose_anything(self):
        def add(number):
            for i in range(5):
                name = f"word {'abcdefgh'[number]} {'abcde'[i]}"
                DictionaryFile(self.path).change(lambda book: book.entries.update({server.id_of(name, "right"): {
                    "heard": name, "meant": "right", "context": "", "anywhere": True, "typed": True, "by_hand": 0, "by_ai": 0, "undone": 0, "kept": 0, "used": 0, "changed": 1}}))
        before = len(self.file.read().entries)
        writers = [threading.Thread(target=add, args=(i,)) for i in range(8)]
        for one in writers:
            one.start()
        for one in writers:
            one.join()
        self.assertEqual(before + 40, len(self.file.read().entries))
        self.assertEqual(["living_voice_dictionary.json"], os.listdir(self.folder))

    def test_a_lock_is_respected_until_it_is_stale(self):
        lock = self.folder / "living_voice_dictionary.json.lock"
        lock.write_text("somebody else")
        self.file.WAIT = 0.2
        with self.assertRaises(DictionaryError):
            self.file.change(lambda book: None)
        self.assertEqual("somebody else", lock.read_text())
        os.utime(lock, (time.time() - 60,) * 2)
        self.file.change(lambda book: None)
        self.assertFalse(lock.exists())

    def test_a_failed_change_leaves_the_old_file_and_no_lock(self):
        before = self.path.read_bytes()
        with self.assertRaises(ZeroDivisionError):
            self.file.change(lambda book: 1 / 0)
        self.assertEqual((before, ["living_voice_dictionary.json"]), (self.path.read_bytes(), os.listdir(self.folder)))

    def test_it_keeps_to_the_limits(self):
        def fill(book):
            for i in range(1_000):
                name = "word " + "".join(chr(97 + int(c)) for c in str(i))
                book.entries[server.id_of(name, "x")] = {"heard": name, "meant": "x", "context": "", "anywhere": True, "typed": False, "by_hand": 0, "by_ai": 0, "undone": 0, "kept": 0, "used": 0, "changed": i}
        self.file.change(fill)
        book = self.file.read()
        self.assertEqual(server.MOST_ENTRIES, len(book.entries))
        self.assertIn(server.id_of("sugar taint", "Sugartaint"), book.entries)


class ToolsTest(WithFile):
    """Every tool, as an AI sees it: the server runs as a program of its own, and the client of the mcp package talks to it over stdio."""

    def talk(self, conversation):
        async def run():
            program = StdioServerParameters(command=sys.executable, args=[SERVER], env={"VOICE_DICTIONARY": str(self.path)})
            async with Client(program) as client:
                return await conversation(client)
        return asyncio.run(asyncio.wait_for(run(), 60))

    def test_the_whole_way(self):
        async def conversation(client):
            tools = {tool.name: tool for tool in (await client.list_tools()).tools}
            self.assertEqual({"look_up", "list_entries", "fix_text", "save_entry", "forget_entry"}, set(tools))
            self.assertTrue(all(tools[name].annotations.read_only_hint for name in ("look_up", "list_entries", "fix_text")))
            self.assertTrue(tools["forget_entry"].annotations.destructive_hint)

            async def call(name, **arguments):
                result = await client.call_tool(name, arguments)
                self.assertFalse(result.is_error, result.content)
                return result.structured_content

            found = await call("look_up", phrase="Spiral")
            self.assertEqual([("squirrel", "mascot tree", True)], [(one["meant"], one["near"], one["in_use"]) for one in found["found"]])
            self.assertEqual(["ninja sick"], [one["heard"] for one in (await call("look_up", phrase="ninja"))["similar"]])
            self.assertEqual(10, (await call("list_entries"))["total"])
            self.assertEqual(8, (await call("list_entries", only_in_use=True))["total"])
            self.assertEqual(3, len((await call("list_entries", limit=3, offset=2))["entries"]))

            await call("save_entry", heard="Rack coon!", meant="raccoon")
            await call("save_entry", heard="tint", meant="Taint", near="sugar")
            fixed = await call("fix_text", text="The rack coon has a tint. Get on the ground. I want more sugar and tint.")
            self.assertEqual("The raccoon has a tint. Get on the ground. I want more sugar and Taint.", fixed["text"])
            self.assertEqual(["Get on the ground."], fixed["probably_noise"])

            gone = await call("forget_entry", heard="rack coon")
            self.assertEqual("raccoon", gone["forgotten"][0]["meant"])
            self.assertEqual([], (await call("look_up", phrase="rack coon"))["found"])

            resources = (await client.list_resources()).resources
            whole = json.loads((await client.read_resource(resources[0].uri)).contents[0].text)
            self.assertEqual(("living_voice_dictionary", 1, 11), (whole["format"], whole["version"], len(whole["entries"])))

        self.talk(conversation)
        saved = self.saved()
        self.assertIn(server.id_of("rack coon", "raccoon"), [one["id"] for one in saved["gone"]])
        self.assertNotIn("raccoon", json.dumps(saved))

    def test_mistakes_are_explained_and_change_nothing(self):
        before = self.path.read_bytes()

        async def conversation(client):
            async def problem(name, **arguments):
                result = await client.call_tool(name, arguments)
                self.assertTrue(result.is_error)
                return result.content[0].text
            self.assertIn("no such entry", await problem("forget_entry", heard="nobody"))
            self.assertIn("no word", await problem("save_entry", heard="?!", meant="x"))
            self.assertIn("missing", await problem("save_entry", heard="x", meant=" \u200b "))
            self.assertIn("same", await problem("save_entry", heard="x", meant="x"))
            self.assertIn("too long", await problem("save_entry", heard="x", meant="y" * 201))
            self.assertIn("too long", await problem("fix_text", text="y" * 100_001))
            await problem("save_entry", heard="x")

        self.talk(conversation)
        self.assertEqual(before, self.path.read_bytes())

    def test_a_deleted_entry_can_be_added_again(self):
        async def conversation(client):
            await client.call_tool("forget_entry", {"heard": "cal vara", "meant": "Kalvara"})
            await client.call_tool("save_entry", {"heard": "cal vara", "meant": "Kalvara"})
        self.talk(conversation)
        self.assertNotIn(server.id_of("cal vara", "kalvara"), [one["id"] for one in self.saved()["gone"]])
        self.assertIn("cal vara", [one["heard"] for one in self.saved()["entries"]])


class HttpTest(WithFile):
    def start(self, *options, token=None):
        with socket.socket() as free:
            free.bind(("127.0.0.1", 0))
            port = free.getsockname()[1]
        env = {name: value for name, value in os.environ.items() if not name.startswith("VOICE_DICTIONARY")} | ({"VOICE_DICTIONARY_TOKEN": token} if token else {})
        program = subprocess.Popen([sys.executable, SERVER, str(self.path), "--http", "--port", str(port), *options], env=env, stderr=subprocess.PIPE, text=True)
        self.addCleanup(program.stderr.close)
        self.addCleanup(program.wait, 20)
        self.addCleanup(program.terminate)
        for _ in range(200):
            with socket.socket() as door:
                if door.connect_ex(("127.0.0.1", port)) == 0:
                    return f"http://127.0.0.1:{port}", program
            time.sleep(0.05)
        self.fail("it does not start")

    def ask(self, address, **headers):
        """What an unknown visitor gets to see."""
        body = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/list"}).encode()
        request = urllib.request.Request(address, body, {"Content-Type": "application/json", "Accept": "application/json, text/event-stream", **headers})
        try:
            with urllib.request.build_opener(urllib.request.ProxyHandler({})).open(request, timeout=20) as answer:
                return answer.status
        except urllib.error.HTTPError as problem:
            with problem:
                return problem.code

    def use(self, address, token=None):
        async def run():
            headers = {"Authorization": f"Bearer {token}"} if token else {}
            async with httpx2.AsyncClient(headers=headers, trust_env=False) as web, Client(streamable_http_client(address, http_client=web)) as client:
                return (await client.call_tool("fix_text", {"text": "ask cal vara"})).structured_content["text"]
        return asyncio.run(asyncio.wait_for(run(), 60))

    def test_without_a_token_only_this_computer_gets_in(self):
        address, _ = self.start()
        self.assertEqual("ask Kalvara", self.use(f"{address}/mcp"))
        self.assertEqual(200, self.ask(f"{address}/mcp"))
        self.assertEqual(421, self.ask(f"{address}/mcp", Host="my-tunnel.example.com"))
        self.assertEqual(403, self.ask(f"{address}/mcp", **{"X-Forwarded-For": "203.0.113.7"}))
        self.assertEqual(403, self.ask(f"{address}/mcp", Origin="https://a-web-page.example.com"))

    def test_with_a_token_nobody_gets_in_without_it(self):
        address, _ = self.start(token=TOKEN)
        self.assertEqual("ask Kalvara", self.use(f"{address}/mcp", TOKEN))
        self.assertEqual(401, self.ask(f"{address}/mcp"))
        self.assertEqual(401, self.ask(f"{address}/mcp", Authorization="Bearer wrong"))
        self.assertEqual(401, self.ask(f"{address}/mcp", Authorization=f"Basic {TOKEN}"))
        self.assertEqual(401, self.ask(f"{address}/{TOKEN}/mcp"))
        self.assertEqual(200, self.ask(f"{address}/mcp", Authorization=f"Bearer {TOKEN}", Host="my-tunnel.example.com", **{"X-Forwarded-For": "203.0.113.7"}))

    def test_the_token_can_be_a_part_of_the_address(self):
        address, program = self.start("--token-in-address", token=TOKEN)
        self.assertEqual("ask Kalvara", self.use(f"{address}/{TOKEN}/mcp"))
        self.assertEqual(401, self.ask(f"{address}/mcp"))
        self.assertEqual(401, self.ask(f"{address}/{TOKEN[:-1]}/mcp"))
        self.assertEqual(404, self.ask(f"{address}/{TOKEN}/other"))
        program.terminate()
        self.assertNotIn(TOKEN, program.stderr.read())


class StartTest(WithFile):
    def run_it(self, *arguments, **env):
        clean = {name: value for name, value in os.environ.items() if not name.startswith("VOICE_DICTIONARY")}
        return subprocess.run([sys.executable, SERVER, *arguments], env=clean | env, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=60)

    def test_it_does_not_open_up_without_a_token(self):
        for arguments in (["--host", "0.0.0.0"], ["--host", "192.168.1.5"], ["--host", "my-computer.example.com"], ["--token-in-address"]):
            result = self.run_it(str(self.path), "--http", *arguments)
            self.assertEqual(2, result.returncode, arguments)
            self.assertIn("token", result.stderr)

    def test_a_weak_token_is_refused(self):
        result = self.run_it(str(self.path), "--http", VOICE_DICTIONARY_TOKEN="secret")
        self.assertEqual(2, result.returncode)
        self.assertNotIn("secret\n", result.stderr)

    def test_it_says_what_is_missing(self):
        self.assertIn("VOICE_DICTIONARY", self.run_it().stderr)
        self.assertIn("does not exist", self.run_it(str(self.folder / "no" / "a.json")).stderr)

    def test_a_new_token_is_good_enough(self):
        token = self.run_it("--new-token").stdout.strip()
        self.assertEqual(token, server.check_token(token))

    @unittest.skipIf(os.name == "nt" or os.geteuid() == 0, "the administrator may write everywhere")
    def test_a_folder_that_may_not_be_changed_is_explained(self):
        self.folder.chmod(stat.S_IRUSR | stat.S_IXUSR)
        self.addCleanup(self.folder.chmod, stat.S_IRWXU)
        with self.assertRaises(DictionaryError):
            self.file.change(lambda book: None)


if __name__ == "__main__":
    unittest.main()
