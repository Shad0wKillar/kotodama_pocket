"""Run on a disposable, unlocked Android 10+ test installation over ADB."""
import argparse
from pathlib import Path
import secrets
import socket
import struct
import subprocess
import time


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True).strip()


def api_key(path):
    for line in path.read_text().splitlines():
        name, sep, value = line.partition("=")
        if sep and name.strip() == "GROQ_API_KEY":
            return value.strip().strip("'\u0022").encode("ascii")
    raise ValueError("Missing GROQ_API_KEY")


def run(env_file, wav_file):
    token = api_key(env_file)
    clip = wav_file.read_bytes()
    service = "app.kotodama.pocket/.VoiceKeyboard"
    current = adb("shell", "settings", "get", "secure", "default_input_method")
    enabled = service in adb("shell", "ime", "list", "-s").splitlines()
    socket_name = "pocket_" + secrets.token_hex(24)
    port = adb("forward", "tcp:0", "localabstract:" + socket_name)
    process = None
    try:
        process = subprocess.Popen(["adb", "shell", "am", "instrument", "-w", "-e",
                                    "socket", socket_name,
                                    "app.kotodama.pocket.test/app.kotodama.pocket.DeviceChecks"],
                                   stdout=subprocess.PIPE, text=True)
        # Wait for the signed test process to bind before forwarding the fixture.
        for _ in range(120):
            if socket_name in adb("shell", "cat", "/proc/net/unix"):
                break
            if process.poll() is not None:
                raise RuntimeError(process.stdout.read())
            time.sleep(0.2)
        else:
            raise TimeoutError("Device fixture receiver did not start")
        with socket.create_connection(("127.0.0.1", int(port)), timeout=10) as channel:
            channel.sendall(struct.pack(">H", len(token)) + token + struct.pack(">I", len(clip)) + clip)
        result, _ = process.communicate(timeout=220)
        print(result.strip())
        if "result=PASS" not in result:
            raise RuntimeError("Device checks failed")
    finally:
        if process is not None and process.poll() is None:
            process.kill()
            process.wait()
        adb("forward", "--remove", "tcp:" + port)
        adb("shell", "ime", "set", current)
        if not enabled:
            adb("shell", "ime", "disable", service)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("env_file", type=Path)
    parser.add_argument("jfk_wav", type=Path)
    args = parser.parse_args()
    run(args.env_file, args.jfk_wav)
