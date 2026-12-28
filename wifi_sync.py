"""Syncs with Earshot on a phone in the same Wi-Fi network, without any server in between.

This PC asks around in the network. A phone that knows the same key answers, and the PC connects
to it and stays connected. When something changes on either side, the two swap what they have.
Both ends prove they know the key, and everything is encrypted with it. SyncServer.java and
Seal.java are the other end.

The PC sends: "r", length, sealed bundle    or "p", are you still there?
The phone:    16 random bytes at the start, then
              "a", length, sealed bundle    or "n", something changed    or "o", still here
"""

import contextlib
import hashlib
import hmac
import json
import platform
import secrets
import select
import socket
import struct
import threading
import time
import zlib
from collections.abc import Callable

from sync_data import SyncData

PORT = 47815
HELLO = b"EARSHOT2"
LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"  # no lookalikes
CODE_LENGTH = 16
ROUNDS = 100_000
BIGGEST = 1 << 20
BIGGEST_OPENED = 8 << 20
TIMEOUT = 5.0
ANSWER_WAIT = 1.2
SEARCH_EVERY = 5  # seconds, while no phone is connected
PING_EVERY = 45
PAIRING_TIME = 600


PC_NAME = platform.node() or "PC"


def make_code() -> str:
    letters = [secrets.choice(LETTERS) for _ in range(CODE_LENGTH - 1)]
    code = "".join(letters) + _check(letters)
    return " ".join(code[i : i + 4] for i in range(0, CODE_LENGTH, 4))


def _check(letters) -> str:
    total = 3
    for letter in letters:
        total = (total * 7 + LETTERS.index(letter) + 1) % 31
    return LETTERS[total]


def key_of(code: str) -> bytes:
    letters = code.replace(" ", "").encode()
    return hashlib.pbkdf2_hmac("sha256", letters, b"Earshot sync", ROUNDS, 64)


class Seal:
    """Encrypts with HMAC-SHA256 as a stream cipher, then signs the result with a second key."""

    def __init__(self, key: bytes):
        self._secret, self._sign = key[:32], key[32:]

    def tag(self, *parts: bytes) -> bytes:
        return hmac.digest(self._sign, b"".join(parts), "sha256")

    def _cipher(self, start: bytes, data: bytes) -> bytes:
        blocks = (
            hmac.digest(self._secret, start + struct.pack(">I", n), "sha256")
            for n in range((len(data) + 31) // 32)
        )
        stream = b"".join(blocks)[: len(data)]
        mixed = int.from_bytes(data, "big") ^ int.from_bytes(stream, "big")
        return mixed.to_bytes(len(data), "big")

    def close(self, context: bytes, text: bytes) -> bytes:
        start = secrets.token_bytes(16)
        hidden = self._cipher(start, zlib.compress(text))
        return start + hidden + self.tag(context, start, hidden)

    def open(self, context: bytes, sealed: bytes) -> bytes:
        start, hidden, tag = sealed[:16], sealed[16:-32], sealed[-32:]
        if len(sealed) < 48 or not hmac.compare_digest(tag, self.tag(context, start, hidden)):
            raise ValueError("Not from a paired device")
        unpack = zlib.decompressobj()
        text = unpack.decompress(self._cipher(start, hidden), BIGGEST_OPENED)
        if not unpack.eof:
            raise ValueError("Too big")
        return text


def _receive(connection: socket.socket, size: int) -> bytes:
    data = b""
    while len(data) < size:
        piece = connection.recv(min(65536, size - len(data)))
        if not piece:
            raise OSError("The other side stopped")
        data += piece
    return data


def _own_addresses() -> list[str]:
    """One for each network, because Windows sends a broadcast into only one of them."""
    try:
        found = socket.gethostbyname_ex(socket.gethostname())[2]
    except OSError:
        found = []
    return [address for address in found if not address.startswith("127.")] or [""]


class _Phone:
    """The open connection to one phone."""

    def __init__(self, seal: Seal, address: tuple[str, int]):
        self.host = address[0]
        self.news = True  # there is something to swap
        self.pinged_at = time.monotonic()
        self._waiting = False  # for the answer to a ping
        self._seal = seal
        self._round = 0
        self.socket = socket.create_connection(address, TIMEOUT)
        try:
            self.socket.settimeout(TIMEOUT)
            self.socket.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            self._challenge = _receive(self.socket, 16)
        except OSError:
            self.socket.close()
            raise

    def _hear(self) -> bytes:
        kind = _receive(self.socket, 1)
        if kind == b"n":
            self.news = True
        elif kind == b"o":
            self._waiting = False
        elif kind != b"a":
            raise ValueError("Not a phone")
        return kind

    def listen(self):
        """Call when something has arrived outside a swap."""
        if self._hear() == b"a":
            raise ValueError("An answer to nothing")

    def ping(self):
        if self._waiting:
            raise OSError("The phone is gone")
        self._waiting = True
        self.pinged_at = time.monotonic()
        self.socket.sendall(b"p")

    def swap(self, bundle: dict) -> dict:
        """Sends what this PC has and returns what the phone has."""
        self.news = False
        self._round += 1
        occasion = self._challenge + struct.pack(">I", self._round)
        sealed = self._seal.close(b"from the PC" + occasion, json.dumps(bundle).encode())
        self.socket.sendall(b"r" + struct.pack(">I", len(sealed)) + sealed)
        while self._hear() != b"a":
            pass
        size = struct.unpack(">I", _receive(self.socket, 4))[0]
        if size > BIGGEST:
            raise ValueError("Too big")
        answer = _receive(self.socket, size)
        return json.loads(self._seal.open(b"from the phone" + occasion + sealed[:16], answer))


class WifiSync:
    def __init__(
        self,
        data: SyncData,
        log: Callable[[], dict],
        apply: Callable[[dict], None],
        on_change: Callable[[], None] = lambda: None,
        port: int = PORT,
        targets: tuple[str, ...] = ("255.255.255.255",),
    ):
        """log() returns this PC's own listening. apply() gets the settings that changed."""
        self.data = data
        self._log = log
        self._apply = apply
        self._on_change = on_change
        self._port = port
        self._targets = targets
        self._seal = Seal(bytes.fromhex(data.key)) if data.key else None
        self._pairing_until = time.monotonic() + PAIRING_TIME if data.code else 0.0
        self._phones: list[_Phone] = []
        self._changed = threading.Event()
        self._bell, self._ringer = socket.socketpair()  # interrupts the wait in _wait()
        self._bell.setblocking(False)
        self._running = True

    def state(self) -> dict:
        """What App settings shows; see sync.js."""
        partner = self.data.partner or {}
        return {
            "code": self.data.code,
            "name": partner.get("name"),
            "time": partner.get("time"),
            "live": bool(self._phones),
            "waiting": bool(self.data.key) and not partner,
        }

    def pair(self, values: dict[str, tuple]):
        """Starts looking for a phone that enters the new code.

        values: each setting, and whether someone chose it. Those win over untouched ones.
        """
        self._seal = None
        self.data.forget()
        self.data.code = make_code()
        key = key_of(self.data.code)
        self.data.key = key.hex()
        for name, (value, chosen) in values.items():
            self.data.note(name, value, when=int(chosen))
        self.data.save()
        self._pairing_until = time.monotonic() + PAIRING_TIME
        self._seal = Seal(key)
        self._on_change()
        self._ring()

    def stop_syncing(self):
        self._seal = None
        self.data.forget()
        self._on_change()
        self._ring()

    def note(self, name: str, value):
        self.data.note(name, value)
        self.tell()

    def tell(self):
        """There is something new on this PC."""
        self._changed.set()
        self._ring()

    def _ring(self):
        with contextlib.suppress(OSError):
            self._ringer.send(b".")

    def start(self):
        threading.Thread(target=self._run, daemon=True).start()

    def stop(self):
        self._running = False
        self._ring()

    def _run(self):
        seal = self._seal
        while self._running:
            if self._seal is not seal:  # paired anew, or stopped
                self._hang_up(*self._phones)
                seal = self._seal
            if seal and not self._phones:
                self.look()
            self._wait()
            self.serve()
        self._hang_up(*self._phones)

    def _wait(self):
        """Until a phone says something, something changes here, or it is time to look again."""
        wait = PING_EVERY if self._phones else SEARCH_EVERY if self._seal else None
        if any(phone.news for phone in self._phones):
            wait = 0
        heard = [self._bell, *(phone.socket for phone in self._phones)]
        for ready in select.select(heard, [], [], wait)[0]:
            if ready is self._bell:
                with contextlib.suppress(BlockingIOError):
                    self._bell.recv(1024)

    def look(self):
        """Finds the phones that are awake, and connects to them."""
        if not self.data.partner and time.monotonic() > self._pairing_until:
            self.stop_syncing()  # nobody entered the code
            return
        seal = self._seal
        for address in self._find(seal) if seal else ():
            try:
                self._phones.append(_Phone(seal, address))
            except OSError as exc:
                print(f"[Sync] {address[0]}: {exc}")

    def serve(self) -> int:
        """Swaps with every phone where something is new. Returns how many swaps worked."""
        if self._changed.is_set():
            self._changed.clear()
            for phone in self._phones:
                phone.news = True
        done = 0
        for phone in list(self._phones):
            try:
                while select.select([phone.socket], [], [], 0)[0]:
                    phone.listen()
                if phone.news:
                    self._take(phone, phone.swap(self.data.bundle(PC_NAME, self._log())))
                    done += 1
                elif time.monotonic() - phone.pinged_at >= PING_EVERY:
                    phone.ping()
            except (OSError, ValueError, zlib.error) as exc:
                print(f"[Sync] {phone.host}: {exc}")
                self._hang_up(phone)
        return done

    def _hang_up(self, *phones: _Phone):
        for phone in phones:
            self._phones.remove(phone)
            phone.socket.close()
        if phones:
            self._on_change()

    def _take(self, phone: _Phone, theirs: dict):
        if phone._seal is not self._seal:
            return  # stopped meanwhile
        changed = self.data.merge(theirs)
        self.data.code = None
        self.data.partner = {
            "name": str(theirs.get("name") or "Phone")[:60],
            "address": phone.host,
            "time": round(time.time() * 1000),
        }
        self.data.save()
        if changed:
            self._apply(changed)
        self._on_change()

    def _find(self, seal: Seal) -> set[tuple[str, int]]:
        ask = secrets.token_bytes(16)
        question = HELLO + ask + seal.tag(b"find", ask)
        known = (self.data.partner or {}).get("address")
        targets = [*self._targets, *([known] if known else [])]
        sockets = []
        for own in _own_addresses():
            try:
                asker = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                sockets.append(asker)
                asker.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                asker.bind((own, 0))
                for target in targets:
                    asker.sendto(question, (target, self._port))
            except OSError:
                continue  # that network is down
        found = {}
        until = time.monotonic() + ANSWER_WAIT
        while sockets and (left := until - time.monotonic()) > 0:
            for ready in select.select(sockets, [], [], left)[0]:
                try:
                    answer, (host, _) = ready.recvfrom(256)
                except OSError:
                    continue  # Windows reports a closed port here
                port, tag = answer[8:10], answer[10:]
                if answer[:8] == HELLO and hmac.compare_digest(tag, seal.tag(b"here", ask, port)):
                    found[struct.unpack(">H", port)[0], host] = None
                    until = min(until, time.monotonic() + 0.15)  # another one may answer as well
        for asker in sockets:
            asker.close()
        # A phone that hears the question in two networks answers twice, from the same port.
        return {(host, port) for port, host in {port: host for port, host in found}.items()}
