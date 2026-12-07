"""
Realme / OPPO / OnePlus (OPOv1 / HeyMelody) Bluetooth Wire Protocol
Handles packet framing, command encoding, and response decoding.
"""

import struct
from enum import Enum
from typing import Optional, Tuple, Dict, Any

class ANCMode(Enum):
    OFF = 0x01           # Normal Mode (Noise Cancellation Off)
    TRANSPARENCY = 0x02  # Transparency Mode (Ambient sound)
    ANC_MILD = 0x04      # Noise Cancellation - Mild
    ANC_MAX = 0x08       # Noise Cancellation - Max
    ANC_MODERATE = 0x10  # Noise Cancellation - Moderate
    ANC_SMART = 0x20     # Noise Cancellation - Smart

    @classmethod
    def from_value(cls, val: int):
        for mode in cls:
            if mode.value == val:
                return mode
        if val == 0x00:
            return cls.OFF
        return cls.OFF

    @property
    def is_anc(self) -> bool:
        return self in (
            ANCMode.ANC_MAX,
            ANCMode.ANC_SMART,
            ANCMode.ANC_MILD,
            ANCMode.ANC_MODERATE,
        )

    @property
    def label(self) -> str:
        labels = {
            ANCMode.ANC_MAX: "ANC (Max)",
            ANCMode.ANC_SMART: "ANC (Smart)",
            ANCMode.ANC_MODERATE: "ANC (Moderate)",
            ANCMode.ANC_MILD: "ANC (Mild)",
            ANCMode.TRANSPARENCY: "Transparency",
            ANCMode.OFF: "Normal Mode (Off)",
        }
        return labels.get(self, "Unknown")


class BudsProtocol:
    SYNC_BYTE = 0xAA

    # Command opcodes
    CMD_HELLO = 0x0100
    CMD_AUTH = 0x8500
    CMD_SET_ANC = 0x0404
    CMD_QUERY_ANC = 0x010C
    CMD_QUERY_BATTERY = 0x0106
    CMD_QUERY_DEVICE_INFO = 0x0101

    # Response opcodes
    RSP_ACK_ANC = 0x8404
    RSP_BROADCAST = 0x0204   # Hardware state notification
    RSP_QUERY_ANC = 0x810C
    RSP_QUERY_BATTERY = 0x8106

    def __init__(self):
        self._seq = 1

    def _next_seq(self) -> int:
        s = self._seq
        self._seq = (self._seq + 1) & 0xFF
        if self._seq == 0:
            self._seq = 1
        return s

    def build_frame(self, cmd: int, payload: bytes = b"", seq: Optional[int] = None) -> bytes:
        """
        Frame layout:
        AA | LEN | 00 00 | cmd_lo cmd_hi | seq | plen_lo plen_hi | payload...
        Total length following LEN is: 2 (padding) + 2 (cmd) + 1 (seq) + 2 (plen) + len(payload) = 7 + len(payload)
        """
        if seq is None:
            seq = self._next_seq()

        plen = len(payload)
        rem_len = 7 + plen
        frame = bytearray()
        frame.append(self.SYNC_BYTE)
        frame.append(rem_len & 0xFF)
        frame.extend(b"\x00\x00") # 2 padding bytes
        frame.extend(struct.pack("<H", cmd))
        frame.append(seq & 0xFF)
        frame.extend(struct.pack("<H", plen))
        if payload:
            frame.extend(payload)
        return bytes(frame)

    def build_hello(self) -> bytes:
        return self.build_frame(self.CMD_HELLO, b"")

    def build_auth_token(self) -> bytes:
        # Common handshake validation token used across OPOv1 devices
        token_payload = b"\x00\xB5\x50\xA0\x69"
        return self.build_frame(self.CMD_AUTH, token_payload)

    def build_set_anc(self, mode: ANCMode, level: int = 1) -> bytes:
        """
        Sets ANC mode:
        Payload: 0x01 (category flag), 0x01 (action flag), mode_byte
        """
        payload = bytes([0x01, 0x01, mode.value])
        return self.build_frame(self.CMD_SET_ANC, payload)

    def build_query_anc(self) -> bytes:
        return self.build_frame(self.CMD_QUERY_ANC, b"\x01")

    def build_query_battery(self) -> bytes:
        return self.build_frame(self.CMD_QUERY_BATTERY, b"")

    @classmethod
    def parse_frames(cls, data: bytes) -> Tuple[list, bytes]:
        """
        Parse valid frames from incoming buffer, returns (list_of_parsed_dicts, unparsed_remaining_bytes)
        """
        frames = []
        idx = 0
        while idx < len(data):
            if data[idx] != cls.SYNC_BYTE:
                idx += 1
                continue

            if idx + 2 > len(data):
                break

            rem_len = data[idx + 1]
            total_frame_len = 2 + rem_len

            if idx + total_frame_len > len(data):
                break  # Incomplete frame, wait for more data

            frame_bytes = data[idx : idx + total_frame_len]
            idx += total_frame_len

            parsed = cls.decode_frame(frame_bytes)
            if parsed:
                frames.append(parsed)

        return frames, data[idx:]

    @staticmethod
    def parse_battery_payload(payload: bytes) -> dict:
        """
        Parses OPOv1 battery payload.
        Format: [count][(component, level | charging<<7) * count]
        or [status][count][(component, level | charging<<7) * count]
        where component: 1 = Left, 2 = Right, 3 = Case/Box, 4 = Single
        """
        batt = {}
        if not payload or len(payload) < 2:
            return batt

        # Skip status byte if first byte is 0x00 and second is valid count (1..4)
        if len(payload) >= 3 and payload[0] == 0x00 and payload[1] in (1, 2, 3, 4):
            data = payload[2:]
        elif payload[0] in (1, 2, 3, 4):
            data = payload[1:]
        else:
            data = payload

        idx = 0
        while idx + 1 < len(data):
            comp_id = data[idx]
            val_byte = data[idx + 1]
            charging = bool(val_byte & 0x80)
            pct = val_byte & 0x7F

            if 0 <= pct <= 100:
                if comp_id == 1:
                    batt["left"] = pct
                    batt["charging_left"] = charging
                elif comp_id == 2:
                    batt["right"] = pct
                    batt["charging_right"] = charging
                elif comp_id == 3:
                    batt["case"] = pct if pct > 0 else None
                    batt["charging_case"] = charging
                elif comp_id == 4:
                    batt["left"] = pct
                    batt["right"] = pct
            idx += 2

        return batt

    @classmethod
    def decode_frame(cls, frame: bytes) -> Optional[Dict[str, Any]]:
        """
        Decodes a single raw frame.
        """
        if len(frame) < 9 or frame[0] != cls.SYNC_BYTE:
            return None

        rem_len = frame[1]
        cmd = struct.unpack("<H", frame[4:6])[0]
        seq = frame[6]
        plen = struct.unpack("<H", frame[7:9])[0]
        payload = frame[9 : 9 + plen]

        info = {
            "cmd": cmd,
            "cmd_hex": f"0x{cmd:04X}",
            "seq": seq,
            "plen": plen,
            "payload": payload,
            "raw": frame
        }

        # Decode specific known responses
        if cmd == cls.RSP_BROADCAST:
            # ANC Mode broadcast: [0x03, 0x01, 0x01, MODE]
            if len(payload) >= 4 and payload[0] == 0x03 and payload[1] == 0x01:
                mode_val = payload[3]
                info["anc_mode"] = ANCMode.from_value(mode_val)
            # Battery event broadcast: [0x01, count, comp1, val1, ...]
            elif len(payload) >= 3 and payload[0] == 0x01:
                batt_info = cls.parse_battery_payload(payload[1:])
                if batt_info:
                    info.update(batt_info)

        elif cmd == cls.RSP_QUERY_ANC:
            # Response to 0x010C [0x01]: [0x00, 0x01, 0x01, MODE]
            if len(payload) >= 4 and payload[0] == 0x00 and payload[3] != 0x00:
                info["anc_mode"] = ANCMode.from_value(payload[3])

        elif cmd == cls.RSP_ACK_ANC:
            info["ack"] = True

        elif cmd == cls.RSP_QUERY_BATTERY:
            batt_info = cls.parse_battery_payload(payload)
            if batt_info:
                info.update(batt_info)

        return info
