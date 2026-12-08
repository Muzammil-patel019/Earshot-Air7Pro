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
    CMD_QUERY_GESTURES = 0x0108
    CMD_SET_GESTURE = 0x0401
    CMD_QUERY_ANC_CYCLE = 0x010B
    CMD_SET_ANC_CYCLE = 0x040B
    CMD_QUERY_IN_EAR = 0x010D
    CMD_SET_IN_EAR = 0x0403
    FEATURE_IN_EAR = 0x04
    FEATURE_GAME_MODE = 0x06
    FEATURE_DUAL_CONNECTION = 0x11
    FEATURE_HI_RES = 0x18
    FEATURE_SPATIAL_AUDIO = 0x1B
    CMD_QUERY_VOLUME_ENHANCER = 0x0110
    CMD_SET_VOLUME_ENHANCER = 0x0407
    CMD_QUERY_DUAL_DEVICES = 0x0112
    CMD_DEVICE_ACTION = 0x040B

    # Response opcodes
    RSP_ACK_ANC = 0x8404
    RSP_BROADCAST = 0x0204   # Hardware state notification
    RSP_QUERY_ANC = 0x810C
    RSP_QUERY_BATTERY = 0x8106
    RSP_QUERY_GESTURES = 0x8108
    RSP_ACK_GESTURE = 0x8401
    RSP_QUERY_ANC_CYCLE = 0x810B
    RSP_ACK_ANC_CYCLE = 0x840B
    RSP_QUERY_IN_EAR = 0x810D
    RSP_ACK_IN_EAR = 0x8403
    RSP_QUERY_VOLUME_ENHANCER = 0x8110
    RSP_ACK_VOLUME_ENHANCER = 0x8407
    RSP_QUERY_DUAL_DEVICES = 0x8112
    RSP_ACK_DEVICE_ACTION = 0x840B

    GESTURE_ACTION_LABELS = {
        0x00: "None",
        0x01: "Play/Pause",
        0x02: "Next track",
        0x03: "Previous track",
        0x04: "Voice Assistant",
        0x05: "Game mode",
        0x06: "Volume up",
        0x07: "Volume down",
        0x08: "Switch noise control modes",
    }
    SIDE_TO_BYTE = {"left": 0x01, "right": 0x02}
    BYTE_TO_SIDE = {0x01: "left", 0x02: "right"}
    GESTURE_TO_BYTE = {"double": 0x02, "triple": 0x03, "hold": 0x04}
    BYTE_TO_GESTURE = {0x02: "double", 0x03: "triple", 0x04: "hold"}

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

    def build_query_gestures(self) -> bytes:
        return self.build_frame(self.CMD_QUERY_GESTURES, b"")

    def build_set_gesture(self, side: str, gesture: str, action: int) -> bytes:
        s_byte = self.SIDE_TO_BYTE[side]
        g_byte = self.GESTURE_TO_BYTE[gesture]
        return self.build_frame(self.CMD_SET_GESTURE, bytes([0x01, s_byte, 0x01, g_byte, action & 0xFF]))

    def build_query_anc_cycle(self) -> bytes:
        return self.build_frame(self.CMD_QUERY_ANC_CYCLE, b"")

    def build_set_anc_cycle(self, mask: int) -> bytes:
        return self.build_frame(self.CMD_SET_ANC_CYCLE, bytes([mask & 0x07]))

    def build_query_in_ear(self) -> bytes:
        return self.build_frame(
            self.CMD_QUERY_IN_EAR,
            bytes([
                0x05,
                self.FEATURE_IN_EAR,
                self.FEATURE_GAME_MODE,
                self.FEATURE_DUAL_CONNECTION,
                self.FEATURE_HI_RES,
                self.FEATURE_SPATIAL_AUDIO,
            ]),
        )

    def build_set_feature(self, feature_id: int, enabled: bool) -> bytes:
        return self.build_frame(self.CMD_SET_IN_EAR, bytes([feature_id & 0xFF, 0x01 if enabled else 0x00]))

    def build_set_in_ear(self, enabled: bool) -> bytes:
        return self.build_set_feature(self.FEATURE_IN_EAR, enabled)

    def build_set_dual_connection(self, enabled: bool) -> bytes:
        return self.build_set_feature(self.FEATURE_DUAL_CONNECTION, enabled)

    def build_query_volume_enhancer(self) -> bytes:
        return self.build_frame(self.CMD_QUERY_VOLUME_ENHANCER, b"")

    def build_set_volume_enhancer(self, enabled: bool) -> bytes:
        return self.build_frame(self.CMD_SET_VOLUME_ENHANCER, bytes([0x01 if enabled else 0x00]))

    def build_query_dual_devices(self) -> bytes:
        return self.build_frame(self.CMD_QUERY_DUAL_DEVICES, b"")

    def build_device_action(self, mac_raw: bytes, action: int) -> bytes:
        """action: 0=disconnect, 1=connect, 2=forget; mac_raw is 6 bytes in list order."""
        return self.build_frame(self.CMD_DEVICE_ACTION, b"\x01" + mac_raw[:6] + bytes([action & 0xFF]))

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
            # Dual connection devices broadcast: [0x06, count, entries...]
            elif len(payload) >= 2 and payload[0] == 0x06:
                info["dual_devices"] = cls.parse_dual_devices(payload[1:])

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

        elif cmd == cls.RSP_QUERY_GESTURES:
            if len(payload) >= 2 and payload[0] == 0x00:
                count = payload[1]
                gestures = {}
                pos = 2
                for _ in range(count):
                    if pos + 4 > len(payload):
                        break
                    s_byte, _, g_byte, a_byte = payload[pos : pos + 4]
                    pos += 4
                    side = cls.BYTE_TO_SIDE.get(s_byte)
                    gest = cls.BYTE_TO_GESTURE.get(g_byte)
                    if side and gest:
                        gestures[(side, gest)] = a_byte
                if gestures:
                    info["gestures"] = gestures

        elif cmd == cls.RSP_QUERY_ANC_CYCLE:
            if len(payload) >= 2 and payload[0] == 0x00:
                info["anc_cycle_mask"] = payload[1] & 0x07

        elif cmd == cls.RSP_QUERY_IN_EAR:
            if len(payload) >= 2 and payload[0] == 0x00:
                count = payload[1]
                pos = 2
                for _ in range(count):
                    if pos + 2 > len(payload):
                        break
                    fid, fval = payload[pos], payload[pos + 1]
                    pos += 2
                    if fid == cls.FEATURE_IN_EAR:
                        info["in_ear"] = bool(fval)
                    elif fid == cls.FEATURE_GAME_MODE:
                        info["game_mode"] = bool(fval)
                    elif fid == cls.FEATURE_DUAL_CONNECTION:
                        info["dual_enabled"] = bool(fval)
                    elif fid == cls.FEATURE_HI_RES:
                        info["hi_res"] = bool(fval)
                    elif fid == cls.FEATURE_SPATIAL_AUDIO:
                        info["spatial_audio"] = bool(fval)

        elif cmd == cls.RSP_QUERY_VOLUME_ENHANCER:
            if len(payload) >= 2 and payload[0] == 0x00:
                info["volume_enhancer"] = bool(payload[1])

        elif cmd == cls.RSP_QUERY_DUAL_DEVICES:
            if len(payload) >= 2 and payload[0] == 0x00:
                info["dual_devices"] = cls.parse_dual_devices(payload[1:])

        return info

    @staticmethod
    def parse_dual_devices(data: bytes) -> list:
        """
        Parses OPOv1 dual-connection device list:
        <count> then entries: <MAC 6 bytes reversed> <len> <state> <flags> <nameLen> <name UTF-8>
        """
        devices = []
        if not data:
            return devices
        count = data[0]
        pos = 1
        for _ in range(count):
            if pos + 7 > len(data):
                break
            mac_raw = bytes(data[pos : pos + 6])
            entry_len = data[pos + 6]
            pos += 7
            if pos + entry_len > len(data) or entry_len < 3:
                break
            entry = data[pos : pos + entry_len]
            pos += entry_len
            state = entry[0]
            flags = entry[1]
            name_len = entry[2]
            name_bytes = entry[3 : 3 + name_len]
            name = name_bytes.decode("utf-8", errors="replace").rstrip("\x00") or "Unknown Device"
            mac_str = ":".join(f"{b:02X}" for b in reversed(mac_raw))
            devices.append({
                "mac_raw": mac_raw,
                "mac": mac_str,
                "state": state,
                "connected": state == 0x02,
                "flags": flags,
                "is_this_device": bool(flags & 0x01),
                "is_main": bool(flags & 0x02),
                "is_playing": bool(flags & 0x04),
                "name": name,
            })
        return devices
