"""Exercise an installed Forge 43.5.0 server using disposable worlds and its console."""
import argparse
import gzip
import queue
import struct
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
        return self.file.read(self.number('H')).decode('utf-8', errors='replace')

    def read(self, tag_type):
        if 1 <= tag_type <= 6:
            return self.number('bhiqfd'[tag_type - 1])
        if tag_type in (7, 11, 12):
            component = {7: 'b', 11: 'i', 12: 'q'}[tag_type]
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
        if reader.number('B') != 10:
            raise ValueError(f'Expected a compound NBT root in {path}')
        reader.string()
        return reader.read(10)


def nbt_string(text):
    encoded = text.encode("utf-8")
    return struct.pack(">H", len(encoded)) + encoded


def nbt_compound(fields):
    return b"".join(bytes([kind]) + nbt_string(key) + payload
                    for key, (kind, payload) in fields.items()) + b"\0"


def nbt_island(record):
    tags = {
        "dimension": (8, nbt_string(record["dimension"])),
        "center": (4, struct.pack(">q", record["center"])),
        "id": (11, struct.pack(">5i", 4, *record["id"])),
        "linked": (1, bytes([record["linked"]])),
        "rim": (12, struct.pack(">i" + "q" * len(record["rim"]), len(record["rim"]), *record["rim"])),
    }
    for key in ("level", "dirt", "bricks", "xp"):
        tags[key] = (3, struct.pack(">i", record[key]))
    if job := record.get("job"):
        tags["job"] = (10, nbt_compound({key: (3, struct.pack(">i", value)) for key, value in job.items()}))
    return nbt_compound(tags)


def fixture(path, starter, data_version):
    # Write an already authorized level-one job at an independent center.
    # The obstacle is added after authorization to exercise persisted pause/resume.
    building = {
        "dimension": "minecraft:overworld", "center": (56 << 38) | 110,
        "id": [1638, 36254, 5613, 8379], "linked": 1, "rim": [],
        "level": 0, "dirt": 0, "bricks": 0, "xp": 0,
        "job": {"target": 1, "cursor": 0, "dirt": 4821, "bricks": 557, "xp": 5,
                "quotedDirt": 4821, "quotedBricks": 557},
    }
    legacy = {
        "dimension": "minecraft:overworld", "center": (88 << 38) | 110,
        "id": [3721, 21354, 4920, 6568], "linked": 0, "rim": [],
        "level": 0, "dirt": 40001, "bricks": 35002, "xp": 3,
    }
    islands = (starter, building, legacy)
    mod_data = nbt_compound({
        "starterCreated": (1, b"\1"),
        "islands": (9, struct.pack(">Bi", 10, len(islands)) + b"".join(map(nbt_island, islands))),
        "vaults": (9, struct.pack(">Bi", 10, 0)),
    })
    raw = b"\x0a\0\0" + nbt_compound({
        "DataVersion": (3, struct.pack(">i", data_version)),
        "data": (10, mod_data),
    })
    path.write_bytes(gzip.compress(raw))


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

    def wait_for(self, predicate, reason, timeout=240):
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
        server.send("setblock 56 110 0 skyisland:island_core[locked=true]")
        server.send("setblock 56 100 0 minecraft:chest")
        server.send("setblock 88 110 0 skyisland:island_core")
        server.send("save-all flush")
        server.wait_for(lambda line: "Saved the game" in line, "world save")
    level = read_nbt(directory / world / "level.dat")["Data"]
    assert (level["SpawnX"], level["SpawnY"], level["SpawnZ"]) == (1, 101, 0)
    print("PASS registered_safe_spawn", flush=True)
    data_path = directory / world / "data" / "skyisland.dat"
    saved = read_nbt(data_path)
    data = saved["data"]
    starter, = data["islands"]
    assert data["starterCreated"] == starter["level"] == starter["linked"] == 1
    assert starter["dirt"] == starter["bricks"] == starter["xp"] == 0
    print("PASS free_level_one_with_empty_storage", flush=True)
    total += 2
    fixture(data_path, starter, saved["DataVersion"])
    with Server(directory, world) as server:
        server.wait_for(lambda line: 'Done (' in line and 'For help, type "help"' in line, "server restart")
        total += server.assertions({
            "starter_not_regenerated": "if block 2 100 0 minecraft:air",
            "starter_remains_linked": "if block 0 100 0 skyisland:island_core[locked=true]",
        })
        time.sleep(4)
        total += server.assertions({
            "partially_built_base": "if block 44 100 0 minecraft:stone_bricks",
            "new_obstruction_preserved": "if block 56 100 0 minecraft:chest",
        })
    _, paused, legacy = read_nbt(data_path)["data"]["islands"]
    assert (legacy["dirt"], legacy["bricks"], legacy["xp"]) == (40001, 35002, 3)
    job = paused["job"]
    assert paused["level"] == 0 and 0 < job["cursor"] < 5378 and job["xp"] == 5
    assert job["bricks"] < 557 and job["dirt"] < 4821
    print("PASS partial_job_and_reservation_saved", flush=True)
    total += 1
    with Server(directory, world) as server:
        server.wait_for(lambda line: 'Done (' in line and 'For help, type "help"' in line, "paused job restart")
        server.send("setblock 56 100 0 minecraft:air")
        time.sleep(6)
        total += server.assertions({
            "resumed_base": "if block 56 100 0 minecraft:stone_bricks",
            "resumed_rim": "if block 68 110 0 minecraft:stone_bricks",
        })
    _, resumed, legacy = read_nbt(data_path)["data"]["islands"]
    assert (legacy["dirt"], legacy["bricks"], legacy["xp"]) == (40001, 35002, 3)
    print("PASS legacy_material_surplus_and_partial_xp_survive_restarts", flush=True)
    total += 1
    assert resumed["level"] == 1 and "job" not in resumed
    assert resumed["dirt"] == resumed["bricks"] == resumed["xp"] == 0
    print("PASS active_job_resumed_without_recharging", flush=True)
    total += 1
    print(f"{total} production smoke checks passed", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("forge_directory", type=Path)
    parser.add_argument("--world", default="skyisland-smoke")
    args = parser.parse_args()
    workspace = args.forge_directory.resolve()
    if Path(args.world).name != args.world or args.world == '..':
        parser.error("provide a world name instead of a path")
    if (workspace / args.world / "level.dat").exists():
        parser.error("choose a new disposable world name")
    run(workspace, args.world)
