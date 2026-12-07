#!/usr/bin/env python3
"""
KAI Studio Pro License Offline Signer & Key Generator (ECDSA P-256).
Works on Windows/Linux using Java (bundled with Android Studio) OR OpenSSL,
zero extra pip packages required!

Usage examples:
  1. Generate a device-bound offline KPRO1 token (for Telegram manual delivery / VIP / owner testing):
       python kaiser_keygen.py sign --device A1B2-C3D4-E5F6 --key KAI-VIP-0001
  2. Generate an unbound offline KPRO1 token (for personal dev testing only!):
       python kaiser_keygen.py sign --device ANY --key KAI-OWNER-DEV
  3. Generate 20 random KAI-XXXX-XXXX-XXXX keys + SQL INSERT statements for SQLite:
       python kaiser_keygen.py batch --count 20 --max-devices 3
"""
import argparse, base64, json, os, secrets, subprocess, tempfile, time

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
DEFAULT_PRIV_PEM = os.path.normpath(os.path.join(SCRIPT_DIR, "..", "PRIVATE_KEEP_SECRET", "kaiser_pro_ec_private.pem"))

ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

def gen_key():
    return "KAI-" + "-".join("".join(secrets.choice(ALPHABET) for _ in range(4)) for _ in range(3))

def b64url(b: bytes) -> str:
    return base64.urlsafe_b64encode(b).decode("ascii").rstrip("=")

def sign_with_java(priv_pem_path: str, payload_bytes: bytes) -> bytes:
    java_home = os.environ.get("JAVA_HOME", r"C:\Program Files\Android\Android Studio\jbr")
    javac = os.path.join(java_home, "bin", "javac.exe" if os.name == "nt" else "javac")
    java = os.path.join(java_home, "bin", "java.exe" if os.name == "nt" else "java")
    if not os.path.exists(java):
        javac, java = "javac", "java"

    code = r'''
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.Base64;
public class SignTool {
    public static void main(String[] args) throws Exception {
        String pem = new String(Files.readAllBytes(Paths.get(args[0])), "US-ASCII")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s+", "");
        byte[] pkcs8 = Base64.getDecoder().decode(pem);
        PrivateKey pk = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        byte[] payload = Files.readAllBytes(Paths.get(args[1]));
        Signature sig = Signature.getInstance("SHA256withECDSA");
        sig.initSign(pk);
        sig.update(payload);
        Files.write(Paths.get(args[2]), sig.sign());
    }
}
'''
    with tempfile.TemporaryDirectory() as td:
        src = os.path.join(td, "SignTool.java")
        pin = os.path.join(td, "payload.bin")
        sout = os.path.join(td, "sig.bin")
        with open(src, "w", encoding="utf-8") as f:
            f.write(code)
        with open(pin, "wb") as f:
            f.write(payload_bytes)
        subprocess.check_call([javac, src])
        subprocess.check_call([java, "-cp", td, "SignTool", priv_pem_path, pin, sout])
        return open(sout, "rb").read()

def main():
    ap = argparse.ArgumentParser(description="KAI Studio Pro License Keygen")
    sub = ap.add_subparsers(dest="cmd", required=True)

    p_sign = sub.add_parser("sign", help="Sign an offline KPRO1 license token")
    p_sign.add_argument("--device", required=True, help="Device code (XXXX-XXXX-XXXX), 32-hex fingerprint, or ANY")
    p_sign.add_argument("--key", default="", help="Key label (auto-generated if omitted)")
    p_sign.add_argument("--days", type=int, default=0, help="Expiry in days (0 = lifetime)")
    p_sign.add_argument("--priv", default=DEFAULT_PRIV_PEM, help="Path to ECDSA private PEM")

    p_batch = sub.add_parser("batch", help="Generate batch of KAI-XXXX-XXXX-XXXX keys + SQL")
    p_batch.add_argument("--count", type=int, default=10)
    p_batch.add_argument("--max-devices", type=int, default=3)
    p_batch.add_argument("--note", default="manual_batch")

    args = ap.parse_args()
    if args.cmd == "sign":
        key = args.key.strip().upper() if args.key else gen_key()
        now = int(time.time())
        exp = now + args.days * 86400 if args.days > 0 else 0
        payload = {
            "k": key,
            "d": args.device.strip(),
            "t": "pro",
            "e": exp,
            "i": now,
            "v": 1,
        }
        payload_bytes = json.dumps(payload, separators=(",", ":")).encode("utf-8")
        sig_bytes = sign_with_java(args.priv, payload_bytes)
        token = f"KPRO1.{b64url(payload_bytes)}.{b64url(sig_bytes)}"
        print("KEY_ID:", key)
        print("DEVICE:", args.device.strip())
        print("EXPIRES:", "LIFETIME" if exp == 0 else time.strftime("%Y-%m-%d", time.gmtime(exp)))
        print("\nOFFLINE TOKEN (вставить целиком в поле активации в приложении):")
        print(token)
    elif args.cmd == "batch":
        now = int(time.time())
        keys = [gen_key() for _ in range(args.count)]
        print("=== GENERATED KEYS ===")
        for k in keys:
            print(k)
        print("\n=== SQL FOR kaiser_licenses.sqlite ===")
        for k in keys:
            note_esc = args.note.replace("'", "''")
            print(f"INSERT INTO license_keys (license_key, tier, max_devices, expires_at, revoked, note, created_at) VALUES ('{k}', 'pro', {args.max_devices}, 0, 0, '{note_esc}', {now});")

if __name__ == "__main__":
    main()
