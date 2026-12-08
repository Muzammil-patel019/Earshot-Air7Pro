"""
Bluetooth Transport Manager for Realme Buds Air 7 on Windows.
Supports both native Winsock RFCOMM (oppointeraction GUID) and Serial COM Port.
Provides auto-reconnection and event callbacks.
"""

import ctypes
from ctypes.wintypes import USHORT, ULONG
import uuid
import time
import threading
import subprocess
import re
from typing import Optional, Callable, Dict, Any

from buds_protocol import BudsProtocol, ANCMode

try:
    import serial
except ImportError:
    serial = None

ws2_32 = ctypes.windll.ws2_32
AF_BTH = 32
SOCK_STREAM = 1
BTHPROTO_RFCOMM = 3

class GUID(ctypes.Structure):
    _fields_ = [
        ("Data1", ctypes.c_ulong),
        ("Data2", ctypes.c_ushort),
        ("Data3", ctypes.c_ushort),
        ("Data4", ctypes.c_ubyte * 8)
    ]

class SOCKADDR_BTH(ctypes.Structure):
    _pack_ = 1
    _fields_ = [
        ("addressFamily", USHORT),
        ("btAddr", ctypes.c_ulonglong),
        ("serviceClassId", GUID),
        ("port", ULONG)
    ]

# Initialize Winsock globally once
_wsa_buf = ctypes.create_string_buffer(512)
ws2_32.WSAStartup(0x0202, _wsa_buf)

OPPO_INTERACTION_UUID = uuid.UUID("0000079A-D102-11E1-9B23-00025B00A5A5")

class BluetoothTransport:
    def __init__(self, target_mac: Optional[str] = None, com_port: Optional[str] = None):
        self.target_mac = target_mac or "18:5C:A1:19:86:6B"
        self.com_port = com_port or "COM5"
        self.protocol = BudsProtocol()

        self._connected = False
        self._current_mode = ANCMode.OFF
        self._battery_info = {"left": None, "right": None, "case": None}
        self._device_name = "realme Buds Air7"
        self._controls = {
            "gestures": {
                ("left", "double"): 0x00,
                ("left", "triple"): 0x00,
                ("left", "hold"): 0x08,
                ("right", "double"): 0x00,
                ("right", "triple"): 0x00,
                ("right", "hold"): 0x08,
            },
            "anc_cycle_mask": 0x07,
            "in_ear": True,
            "volume_enhancer": False,
            "spatial_audio": False,
            "game_mode": False,
            "hi_res": False,
        }
        self._connections = {
            "dual_enabled": True,
            "devices": [],
        }

        # Callbacks
        self.on_state_change: Optional[Callable[[bool, str], None]] = None
        self.on_mode_change: Optional[Callable[[ANCMode], None]] = None
        self.on_battery_change: Optional[Callable[[dict], None]] = None
        self.on_controls_change: Optional[Callable[[dict], None]] = None
        self.on_connections_change: Optional[Callable[[dict], None]] = None

        # Socket / Serial handle
        self._sock = None
        self._serial_port = None
        self._transport_type = None  # "rfcomm" or "serial"

        # Worker thread (started explicitly via start() after callbacks are wired)
        self._running = False
        self._lock = threading.Lock()
        self._rx_thread = None
        self._monitor_thread = None

    def start(self):
        """Starts background connection monitor and auto-reconnect loop."""
        if self._running:
            return
        self._running = True
        self._monitor_thread = threading.Thread(target=self._monitor_loop, daemon=True)
        self._monitor_thread.start()

    @property
    def is_connected(self) -> bool:
        return self._connected

    @property
    def current_mode(self) -> ANCMode:
        return self._current_mode

    @property
    def battery_info(self) -> dict:
        return self._battery_info

    @property
    def device_name(self) -> str:
        return self._device_name

    def auto_detect_device(self) -> bool:
        """Scan Windows PnP for paired Realme/OPPO earbuds and virtual COM ports."""
        try:
            cmd = 'powershell -Command "Get-CimInstance Win32_PnPEntity | Where-Object { $_.Name -like \'*Buds*\' -or $_.Name -like \'*realme*\' } | Select-Object Name, DeviceID"'
            res = subprocess.run(
                cmd,
                capture_output=True,
                text=True,
                timeout=5,
                creationflags=subprocess.CREATE_NO_WINDOW,
            )
            output = res.stdout
            
            # Find MAC address from DeviceID
            mac_match = re.search(r'([0-9A-Fa-f]{12})', output)
            if mac_match:
                raw_mac = mac_match.group(1).upper()
                formatted_mac = ":".join(raw_mac[i:i+2] for i in range(0, 12, 2))
                self.target_mac = formatted_mac
                print(f"[Transport] Detected Earbuds MAC: {self.target_mac}")

            # Check COM ports
            com_match = re.search(r'COM(\d+)', output)
            if com_match:
                self.com_port = f"COM{com_match.group(1)}"
                print(f"[Transport] Detected Earbuds COM Port: {self.com_port}")

            return True
        except Exception as e:
            print(f"[Transport] Auto-detect error: {e}")
            return False

    def _connect_rfcomm(self) -> bool:
        """Attempt connection via Winsock Bluetooth RFCOMM."""
        try:
            sock = ws2_32.socket(AF_BTH, SOCK_STREAM, BTHPROTO_RFCOMM)
            if sock == -1 or sock == 0xFFFFFFFFFFFFFFFF:
                return False

            # Set send/receive timeouts (2.5 seconds)
            timeout = ctypes.c_int(2500)
            ws2_32.setsockopt(sock, 0xFFFF, 0x1006, ctypes.byref(timeout), ctypes.sizeof(timeout))
            ws2_32.setsockopt(sock, 0xFFFF, 0x1005, ctypes.byref(timeout), ctypes.sizeof(timeout))

            sockaddr = SOCKADDR_BTH()
            sockaddr_len = ctypes.c_int(ctypes.sizeof(SOCKADDR_BTH))
            ws2_32.WSAStringToAddressW(f"({self.target_mac})", AF_BTH, None, ctypes.byref(sockaddr), ctypes.byref(sockaddr_len))

            guid_bytes = OPPO_INTERACTION_UUID.bytes_le
            ctypes.memmove(ctypes.byref(sockaddr.serviceClassId), guid_bytes, 16)
            sockaddr.port = 0

            res = ws2_32.connect(sock, ctypes.byref(sockaddr), ctypes.sizeof(SOCKADDR_BTH))
            if res == 0:
                self._sock = sock
                self._transport_type = "rfcomm"
                return True
            else:
                ws2_32.closesocket(sock)
                return False
        except Exception as e:
            return False

    def _connect_serial(self) -> bool:
        """Attempt connection via Virtual Serial COM Port."""
        if not serial or not self.com_port:
            return False
        try:
            s = serial.Serial(self.com_port, baudrate=115200, timeout=1.5, write_timeout=1.5)
            if s.is_open:
                self._serial_port = s
                self._transport_type = "serial"
                return True
        except Exception:
            return False
        return False

    def connect(self) -> bool:
        """Tries Serial COM first (fast), then Winsock RFCOMM."""
        with self._lock:
            if self._connected:
                return True

            success = self._connect_serial()
            if not success:
                success = self._connect_rfcomm()

            if success:
                self._connected = True
                print(f"[Transport] Connected successfully using {self._transport_type}!")

                # Perform handshake in background
                self._rx_thread = threading.Thread(target=self._read_loop, daemon=True)
                self._rx_thread.start()

                self._init_session()

                if self.on_state_change:
                    self.on_state_change(True, f"Connected ({self._transport_type.upper()})")
                return True
            else:
                return False

    def disconnect(self):
        with self._lock:
            was_connected = self._connected
            self._connected = False
            if self._sock:
                try:
                    ws2_32.closesocket(self._sock)
                except Exception:
                    pass
                self._sock = None

            if self._serial_port:
                try:
                    self._serial_port.close()
                except Exception:
                    pass
                self._serial_port = None

            self._transport_type = None

        if was_connected and self.on_state_change:
            self.on_state_change(False, "Disconnected")

    def _send_raw(self, data: bytes) -> bool:
        if not self._connected:
            return False
        try:
            if self._transport_type == "rfcomm" and self._sock:
                buf = (ctypes.c_char * len(data)).from_buffer_copy(data)
                sent = ws2_32.send(self._sock, buf, len(data), 0)
                if sent <= 0:
                    self.disconnect()
                    return False
                return sent == len(data)
            elif self._transport_type == "serial" and self._serial_port:
                self._serial_port.write(data)
                return True
        except Exception as e:
            print(f"[Transport] Send failed: {e}")
            self.disconnect()
            return False
        return False

    def _recv_raw(self, max_bytes: int = 512) -> bytes:
        if not self._connected:
            return b""
        try:
            if self._transport_type == "rfcomm" and self._sock:
                buf = ctypes.create_string_buffer(max_bytes)
                recvd = ws2_32.recv(self._sock, buf, max_bytes, 0)
                if recvd > 0:
                    return bytes(buf.raw[:recvd])
                elif recvd == 0:
                    self.disconnect()
                else:
                    err = ws2_32.WSAGetLastError()
                    if err != 10060:  # 10060 = WSAETIMEDOUT (normal read timeout)
                        self.disconnect()
            elif self._transport_type == "serial" and self._serial_port:
                if self._serial_port.in_waiting > 0:
                    return self._serial_port.read(self._serial_port.in_waiting)
                else:
                    return self._serial_port.read(1)
        except Exception:
            self.disconnect()
        return b""

    def _init_session(self):
        """Send Hello & Token auth frames, then query live ANC & battery state."""
        time.sleep(0.3)
        self._send_raw(self.protocol.build_hello())
        time.sleep(0.3)
        self._send_raw(self.protocol.build_auth_token())
        time.sleep(0.3)
        self._send_raw(self.protocol.build_query_anc())
        self._send_raw(self.protocol.build_query_battery())
        self._send_raw(self.protocol.build_query_gestures())
        self._send_raw(self.protocol.build_query_anc_cycle())
        self._send_raw(self.protocol.build_query_in_ear())
        self._send_raw(self.protocol.build_query_volume_enhancer())
        self._send_raw(self.protocol.build_query_dual_devices())

    def _read_loop(self):
        """Continually reads and parses frames from the active connection."""
        rx_buffer = bytearray()
        while self._connected and self._running:
            chunk = self._recv_raw()
            if not chunk:
                time.sleep(0.05)
                continue

            rx_buffer.extend(chunk)
            frames, remaining = BudsProtocol.parse_frames(bytes(rx_buffer))
            rx_buffer = bytearray(remaining)

            for f in frames:
                self._handle_frame(f)

    def _handle_frame(self, frame_info: dict):
        # Handle hardware broadcast ANC mode
        if "anc_mode" in frame_info:
            new_mode = frame_info["anc_mode"]
            print(f"[Transport] Earbuds broadcasted mode: {new_mode.name} ({new_mode.label})")
            if new_mode != self._current_mode:
                self._current_mode = new_mode
                if self.on_mode_change:
                    self.on_mode_change(self._current_mode)

        # Handle parsed battery info
        has_batt = any(k in frame_info for k in ("left", "right", "case"))
        if has_batt:
            if "left" in frame_info:
                self._battery_info["left"] = frame_info["left"]
                self._battery_info["charging_left"] = frame_info.get("charging_left", False)
            else:
                self._battery_info["left"] = None
                self._battery_info["charging_left"] = False

            if "right" in frame_info:
                self._battery_info["right"] = frame_info["right"]
                self._battery_info["charging_right"] = frame_info.get("charging_right", False)
            else:
                self._battery_info["right"] = None
                self._battery_info["charging_right"] = False

            if "case" in frame_info:
                self._battery_info["case"] = frame_info["case"]
                self._battery_info["charging_case"] = frame_info.get("charging_case", False)
            else:
                self._battery_info["case"] = None
                self._battery_info["charging_case"] = False

            print(f"[Transport] Battery updated: {self._battery_info}")
            if self.on_battery_change:
                self.on_battery_change(self._battery_info)

        # Handle device controls telemetry
        ctrl_updated = False
        if "gestures" in frame_info:
            self._controls["gestures"].update(frame_info["gestures"])
            ctrl_updated = True
        if "anc_cycle_mask" in frame_info:
            self._controls["anc_cycle_mask"] = frame_info["anc_cycle_mask"]
            ctrl_updated = True
        if "in_ear" in frame_info:
            self._controls["in_ear"] = frame_info["in_ear"]
            ctrl_updated = True
        for k in ("volume_enhancer", "spatial_audio", "game_mode", "hi_res"):
            if k in frame_info:
                self._controls[k] = frame_info[k]
                ctrl_updated = True
        if ctrl_updated and self.on_controls_change:
            self.on_controls_change({
                "gestures": dict(self._controls["gestures"]),
                "anc_cycle_mask": self._controls["anc_cycle_mask"],
                "in_ear": self._controls["in_ear"],
                "volume_enhancer": self._controls["volume_enhancer"],
                "spatial_audio": self._controls["spatial_audio"],
                "game_mode": self._controls["game_mode"],
                "hi_res": self._controls["hi_res"],
            })

        conn_updated = False
        if "dual_enabled" in frame_info:
            self._connections["dual_enabled"] = frame_info["dual_enabled"]
            conn_updated = True
        if "dual_devices" in frame_info:
            self._connections["devices"] = frame_info["dual_devices"]
            conn_updated = True
        if conn_updated and self.on_connections_change:
            self.on_connections_change({
                "dual_enabled": self._connections["dual_enabled"],
                "devices": list(self._connections["devices"]),
            })

    def set_gesture(self, side: str, gesture: str, action: int) -> bool:
        pkt = self.protocol.build_set_gesture(side, gesture, action)
        if self._send_raw(pkt):
            self._controls["gestures"][(side, gesture)] = action
            return True
        return False

    def set_anc_cycle_mask(self, mask: int) -> bool:
        pkt = self.protocol.build_set_anc_cycle(mask)
        if self._send_raw(pkt):
            self._controls["anc_cycle_mask"] = mask & 0x07
            return True
        return False

    def set_in_ear_detection(self, enabled: bool) -> bool:
        pkt = self.protocol.build_set_in_ear(enabled)
        if self._send_raw(pkt):
            self._controls["in_ear"] = enabled
            return True
        return False

    def set_volume_enhancer(self, enabled: bool) -> bool:
        pkt = self.protocol.build_set_volume_enhancer(enabled)
        if self._send_raw(pkt):
            self._controls["volume_enhancer"] = enabled
            return True
        return False

    def set_spatial_audio(self, enabled: bool) -> bool:
        pkt = self.protocol.build_set_feature(self.protocol.FEATURE_SPATIAL_AUDIO, enabled)
        if self._send_raw(pkt):
            self._controls["spatial_audio"] = enabled
            return True
        return False

    def set_game_mode(self, enabled: bool) -> bool:
        pkt = self.protocol.build_set_feature(self.protocol.FEATURE_GAME_MODE, enabled)
        if self._send_raw(pkt):
            self._controls["game_mode"] = enabled
            return True
        return False

    def set_hi_res(self, enabled: bool) -> bool:
        pkt = self.protocol.build_set_feature(self.protocol.FEATURE_HI_RES, enabled)
        if self._send_raw(pkt):
            self._controls["hi_res"] = enabled
            return True
        return False

    def set_dual_connection(self, enabled: bool) -> bool:
        pkt = self.protocol.build_set_dual_connection(enabled)
        if self._send_raw(pkt):
            self._connections["dual_enabled"] = enabled
            return True
        return False

    def refresh_dual_devices(self) -> bool:
        if not self._connected:
            return False
        ok1 = self._send_raw(self.protocol.build_query_in_ear())
        ok2 = self._send_raw(self.protocol.build_query_dual_devices())
        return ok1 or ok2

    def device_action(self, mac_raw: bytes, action: int) -> bool:
        pkt = self.protocol.build_device_action(mac_raw, action)
        if self._send_raw(pkt):
            def _requery():
                time.sleep(0.5)
                if self._connected:
                    self._send_raw(self.protocol.build_query_dual_devices())
            threading.Thread(target=_requery, daemon=True).start()
            return True
        return False

    def set_anc_mode(self, mode: ANCMode) -> bool:
        """Sends command to change ANC mode."""
        print(f"[Transport] Requesting mode: {mode.name} ({mode.label})")
        packet = self.protocol.build_set_anc(mode)
        sent = self._send_raw(packet)
        if sent:
            # Optimistically update current mode
            self._current_mode = mode
            if self.on_mode_change:
                self.on_mode_change(self._current_mode)
            return True
        return False

    def _monitor_loop(self):
        """Background thread that checks connection and polls battery."""
        poll_count = 0
        while self._running:
            if not self._connected:
                # Try to connect
                self.connect()
            else:
                poll_count += 1
                # Poll battery every 16 seconds (4 ticks * 4 sec)
                if poll_count >= 4:
                    poll_count = 0
                    try:
                        self._send_raw(self.protocol.build_query_battery())
                    except Exception:
                        pass
            time.sleep(4.0)

    def stop(self):
        self._running = False
        self.disconnect()
