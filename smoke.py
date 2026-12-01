from pathlib import Path
import base64
from hashlib import sha1
import json
import os
import re
from socketserver import TCPServer, StreamRequestHandler
import struct
import subprocess
from threading import Thread
from build import ARTIFACT, BUILD, LIBRARIES

project = Path(__file__).resolve().parent
gson = next((LIBRARIES / "com/google/code/gson/gson").glob("*/*.jar"))
brigadier = next((LIBRARIES / "com/mojang/brigadier").glob("*/*.jar"))
classes = BUILD / "smoke"
classes.mkdir(parents=True, exist_ok=True)
cp = os.pathsep.join(map(str, (ARTIFACT, gson, brigadier)))
subprocess.run(["javac", "--release", "21", "-cp", cp, "-d", str(classes), str(project / "Smoke.java")], check=True)
operations = []
pages = []

class TypewriterFixture(StreamRequestHandler):
    def send_packet(self, packet):
        data = packet.encode("utf-8")
        length = bytes([len(data)]) if len(data) < 126 else b"\x7e" + struct.pack("!H", len(data))
        self.wfile.write(b"\x81" + length + data)

    def packet(self):
        kind, length = self.rfile.read(2)
        assert kind == 0x81 and length & 128
        length &= 127
        if length == 126:
            length = struct.unpack("!H", self.rfile.read(2))[0]
        elif length == 127:
            length = struct.unpack("!Q", self.rfile.read(8))[0]
        mask = self.rfile.read(4)
        data = self.rfile.read(length)
        return bytes(byte ^ mask[i % 4] for i, byte in enumerate(data)).decode("utf-8")

    def handle(self):
        line = self.rfile.readline()
        assert b"GET /socket.io/?EIO=4&transport=websocket&token=12345678-" in line
        headers = {}
        while (line := self.rfile.readline()) not in (b"\r\n", b""):
            key, value = line.strip().split(b":", 1)
            headers[key.lower()] = value.strip()
        assert headers[b"origin"] == b"http://127.0.0.1:9090"
        accept = base64.b64encode(sha1(headers[b"sec-websocket-key"] + b"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").digest())
        self.wfile.write(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n"
                         b"Connection: Upgrade\r\nSec-WebSocket-Accept: " + accept + b"\r\n\r\n")
        self.send_packet('0{"sid":"test","upgrades":[],"pingInterval":25000,"pingTimeout":5000,"maxPayload":1000000}')
        assert self.packet() == "40"
        self.send_packet("2")
        assert self.packet() == "3"
        self.send_packet('42["stagingState","published"]')
        self.send_packet('40{"sid":"test"}')
        count = 1 if self.server.production else 12
        for _ in range(count):
            command = self.packet()
            match = re.fullmatch(r"42(\d+)(\[.*\])", command)
            assert match, command
            sequence, args = match.groups()
            event, data = json.loads(args)
            operations.append(event)
            if event == "fetch":
                assert data in ("pages", "extensions")
                reply = pages if data == "pages" else [{"entries": [{"id": "base_road_network"}]}]
            elif event == "contentModeRequest":
                args = json.loads(data)
                settings = args["data"]
                if settings["fieldPath"] == "nodes":
                    assert args["contentMode"] == "com.typewritermc.roadnetwork.SelectRoadNodeCollectionContentMode"
                    assert settings == {"pageId": "npc", "entryId": "patrol", "fieldPath": "nodes"}
                else:
                    assert args["contentMode"] == "com.typewritermc.roadnetwork.content.RoadNetworkContentMode"
                    assert settings == {"pageId": "roads", "entryId": "plaza", "fieldPath": "artifactId"}
                reply = {"success": True, "message": "opened"}
            elif event == "createPage":
                page = json.loads(data)
                assert page["id"] and page["entries"]
                pages.append(page)
                reply = {"success": True, "message": "staged"}
            elif event in ("createEntry", "updateCompleteEntry"):
                change = json.loads(data)
                page = next(page for page in pages if page["id"] == change["pageId"])
                entry = change["entry"]
                if event == "updateCompleteEntry":
                    page["entries"] = [e for e in page["entries"] if e["id"] != entry["id"]]
                page["entries"].append(entry)
                reply = {"success": True, "message": "updated"}
            else:
                assert event == "publish" and data == ""
                self.server.production = True
                if self.server.empty_publish_ack:
                    self.send_packet("43" + sequence + "[]")
                    return
                reply = {"success": True, "message": "published"}
            self.send_packet("43" + sequence + json.dumps([json.dumps(reply)]))
            if event == "fetch":
                self.send_packet("43" + sequence + json.dumps(["No data found"]))

for empty_ack in (False, True):
    operations.clear()
    pages.clear()
    with TCPServer(("127.0.0.1", 0), TypewriterFixture) as server:
        server.production = False
        server.empty_publish_ack = empty_ack
        server.timeout = 10
        def serve():
            server.handle_request()
            if empty_ack:
                server.handle_request()
        thread = Thread(target=serve, daemon=True)
        thread.start()
        subprocess.run(["java", "-cp", os.pathsep.join((str(classes), cp)), "npc.tools.Smoke",
                        str(project / "tools/sample-npc.json"), str(server.server_address[1])], check=True, timeout=35)
        thread.join(5)
    expected = ["fetch", "fetch", "contentModeRequest", "contentModeRequest", "createPage", "createPage", "createPage", "fetch", "createEntry",
                "updateCompleteEntry", "fetch", "publish"]
    assert operations == expected + (["fetch"] if empty_ack else []), operations
print("Verified one publish request per attempt with both a normal and an empty publish acknowledgement.")
