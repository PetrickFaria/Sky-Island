"""Exercise an installed Forge 43.5.0 server using disposable worlds and its console."""
import argparse
import gzip
import struct
import queue
import subprocess
import threading
import time
from pathlib import Path


class NbtReader:
    def __init__(self, file):
        self.file = file

    def number(self, pattern):
        return struct.unpack('>' + pattern, self.file.read(struct.calcsize('>' + pattern)))[0]

    def string(self):
        return self.file.read(self.number('H')).decode('utf-8',errors='replace')

    def read(self, tag_type):
        if 1 <= tag_type <= 6:
            return self.number('bhiqfd'[tag_type - 1])
        if tag_type in (7, 11, 12):
            component = {7:'b',11:'i',12:'q'}[tag_type]
            return [self.number(component) for _ in range(self.number('i'))]
        if tag_type == 8:
            return self.string()
        if tag_type == 9:
            element = self.number('B')
            return [self.read(element) for _ in range(self.number('i'))]
        if tag_type == 10:
            result = {}
            while field := self.number('B'):
                key = self.string()
                result[key] = self.read(field)
            return result
        raise ValueError(tag_type)

def read_nbt(path):
    with gzip.open(path) as file:
        reader = NbtReader(file)
        assert reader.number('B') == 10
        reader.string()
        return reader.read(10)


class Server:
    def __init__(self, directory, world):
        self.lines = queue.Queue()
        self.log = (directory / f"{world}-smoke.log").open("a", encoding="utf-8")
        self.process = subprocess.Popen(
            ["bash", "run.sh", "nogui", "--world", world],
            cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, text=True, encoding="utf-8", bufsize=1,
        )
        self.reader = threading.Thread(target=self._read, daemon=True)
        self.reader.start()

    def _read(self):
        for line in self.process.stdout:
            self.log.write(line)
            self.log.flush()
            self.lines.put(line)
        self.lines.put(None)

    def __enter__(self):
        return self

    def __exit__(self, *_):
        try:
            if self.process.poll() is None:
                self.send("stop")
                self.process.wait(timeout=45)
        finally:
            if self.process.poll() is None:
                self.process.terminate()
                self.process.wait(timeout=15)
            self.reader.join(timeout=5)
            self.log.close()

    def wait_for(self, predicate, reason, timeout=120):
        end = time.monotonic() + timeout
        while (remaining := end - time.monotonic()) > 0:
            try:
                line = self.lines.get(timeout=remaining)
            except queue.Empty:
                break
            if line is None:
                raise RuntimeError(f"Server exited while waiting for {reason}; see {self.log.name}")
            if predicate(line):
                return
        raise RuntimeError(f"Timed out waiting for {reason}; see {self.log.name}")

    def send(self, command):
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()

    def assertions(self, checks):
        for label, condition in checks.items():
            self.send(f"execute {condition} run say SKY_ASSERT_{label}")
        self.send("say SKY_ASSERT_END")
        observed = set()

        def collect(line):
            if "[Server] SKY_ASSERT_" not in line:
                return False
            mark = line.rstrip().split("SKY_ASSERT_", 1)[1]
            if mark == "END":
                return True
            observed.add(mark)
            return False

        self.wait_for(collect, "assertions", timeout=60)
        if missing := checks.keys() - observed:
            raise AssertionError(f"Conditions failed: {', '.join(sorted(missing))}; see {self.log.name}")
        for label in checks:
            print(f"PASS {label}", flush=True)
        return len(checks)


def at_layers(block, bottom, top):
    return " ".join(f"if block 0 {y} 0 minecraft:{block}" for y in range(bottom, top + 1))


def run(directory, world):
    total = 0
    with Server(directory, world) as server:
        server.wait_for(lambda line: 'Done (' in line and 'For help, type "help"' in line, "server startup")
        checks = {
            "linked_starter": "if block 0 100 0 skyisland:island_core[locked=true]",
            "starter_surface": "if block 1 100 0 minecraft:dirt",
            "starter_rim": "if block 12 100 0 minecraft:stone_bricks",
            "starter_circle_corner": "if block 12 100 12 minecraft:air",
            "base": "if block 0 90 0 minecraft:stone_bricks",
            "air_50": at_layers("air", 40, 89),
            "water_25": at_layers("water", 15, 39),
            "dirt_15": at_layers("dirt", 0, 14),
            "bedrock": "if block 0 -1 0 minecraft:bedrock",
            "ocean_extends_horizontally": "if block 40 39 40 minecraft:water if block -40 15 -40 minecraft:water",
            "nether_dimension": "in minecraft:the_nether if block 0 0 0 minecraft:bedrock",
            "end_dimension": "in minecraft:the_end if block 0 255 0 minecraft:air",
        }
        # /forceload registers the target chunks for subsequent commands.
        server.send("forceload add -40 -40 40 40")
        server.send("execute in minecraft:the_nether run forceload add 0 0")
        server.send("execute in minecraft:the_end run forceload add 0 0")
        server.send("say SKY_WAIT_CHUNKS")
        server.wait_for(lambda line: "[Server] SKY_WAIT_CHUNKS" in line, "queued chunks")
        time.sleep(4)
        total += server.assertions(checks)
        server.send("setblock 2 100 0 minecraft:air")
        server.send("save-all flush")
        server.wait_for(lambda line: "Saved the game" in line, "world save")
    level = read_nbt(directory / world / "level.dat")["Data"]
    assert (level["SpawnX"], level["SpawnY"], level["SpawnZ"]) == (1, 101, 0)
    print("PASS registered_safe_spawn", flush=True)
    data = read_nbt(directory / world / "data" / "skyisland.dat")["data"]
    starter, = data["islands"]
    assert data["starterCreated"] == starter["level"] == starter["linked"] == 1
    assert starter["dirt"] == starter["bricks"] == starter["xp"] == 0
    print("PASS free_level_one_with_empty_storage", flush=True)
    total += 2
    with Server(directory, world) as server:
        server.wait_for(lambda line: 'Done (' in line and 'For help, type "help"' in line, "server restart")
        total += server.assertions({
            "starter_not_regenerated": "if block 2 100 0 minecraft:air",
            "starter_remains_linked": "if block 0 100 0 skyisland:island_core[locked=true]",
        })
    print(f"{total} production smoke checks passed", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("forge_directory", type=Path)
    parser.add_argument("--world", default="skyisland-smoke")
    args = parser.parse_args()
    workspace = args.forge_directory.resolve()
    if (workspace / args.world / "level.dat").exists():
        parser.error("choose a new disposable world name")
    run(workspace, args.world)
