#!/usr/bin/env python3
"""Create a public APK signature block locally. The private key never leaves this computer."""
import argparse
import base64
import hashlib
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import zlib

from apply_signature_block import apply

INPUT_SHA256 = "be734995f0a77cb34341cb2762a8e24967dac1a219aee56e1f4e0796f5f2a367"
CERT_SHA256 = "e5595361238d05ea6aa34199d19530dc5610a47202a930dcba61e748b47e6559"
MAGIC = b"APK Sig Block 42"


def verify(apksigner, apk):
    result = subprocess.run(
        [apksigner, "verify", "--min-sdk-version", "26", "--print-certs", str(apk)],
        check=True, capture_output=True, text=True,
    )
    certs = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)", result.stdout)
    if [c.lower() for c in certs] != [CERT_SHA256]:
        raise ValueError("Certificate does not match the permanent Jessie identity")


def extract_block(apk):
    data = apk.read_bytes()
    end = data.rfind(b"PK\x05\x06")
    if end < 0 or end + 22 != len(data):
        raise ValueError("Invalid APK ZIP directory")
    directory = struct.unpack_from("<I", data, end + 16)[0]
    if data[directory - 16:directory] != MAGIC:
        raise ValueError("Missing APK signing block")
    size = struct.unpack_from("<Q", data, directory - 24)[0] + 8
    start = directory - size
    if start < 0 or struct.unpack_from("<Q", data, start)[0] + 8 != size:
        raise ValueError("Invalid APK signing block")
    return data[start:directory]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True, help="Exact CI app-release.apk")
    parser.add_argument("--keystore", type=Path, required=True, help="Permanent Jessie keystore")
    parser.add_argument("--alias", required=True)
    parser.add_argument("--apksigner", default="apksigner", help="Path to Android SDK apksigner")
    parser.add_argument("--output", type=Path, default=Path("v0.11.36.sigblock.b64"))
    args = parser.parse_args()
    if hashlib.sha256(args.input.read_bytes()).hexdigest() != INPUT_SHA256:
        raise ValueError("Input APK checksum mismatch")
    with tempfile.TemporaryDirectory() as temp:
        signed = Path(temp) / "signed.apk"
        subprocess.run([
            args.apksigner, "sign", "--ks", str(args.keystore), "--ks-key-alias", args.alias,
            "--v1-signing-enabled", "false", "--v2-signing-enabled", "true",
            "--v3-signing-enabled", "false", "--v4-signing-enabled", "false",
            "--out", str(signed), str(args.input),
        ], check=True)
        verify(args.apksigner, signed)
        patch = Path(temp) / "signature.b64"
        patch.write_bytes(base64.b64encode(zlib.compress(extract_block(signed))) + b"\n")
        candidate = Path(temp) / "candidate.apk"
        apply(args.input, patch, candidate)
        verify(args.apksigner, candidate)
        args.output.write_bytes(patch.read_bytes())
    print("Verified public signature block:", args.output)


if __name__ == "__main__":
    main()
