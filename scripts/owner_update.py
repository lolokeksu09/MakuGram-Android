#!/usr/bin/env python3
"""Termux owner-only signing for isolated VentryGram ARM64 debug candidates."""
import argparse
import fcntl
import getpass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess as sp
import tarfile
import tempfile
import zipfile

PACKAGE = "dev.ventry.makugram.web"
REPO = "lolokeksu09/VentryGram"
BRANCH = "port/026-forward-without-author"
ROOT = Path.home() / ".makugram-owner"
ALIAS = "makugram-test"


def require(value, reason):
    if not value:
        raise ValueError(reason)


def output(*args):
    return sp.check_output(args, text=True)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def inspect(apk):
    certs = output("apksigner", "verify", "--verbose", "--print-certs", apk)
    fingerprints = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: ([a-f0-9]{64})$", certs, re.M)
    require(len(fingerprints) == 1 and "Verified using v2 scheme (APK Signature Scheme v2): true" in certs,
            "Expected one verified v2 signer")
    info = output("aapt", "dump", "badging", apk)
    match = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)'", info, re.M)
    require(match and match[1] == PACKAGE, "Unexpected package")
    return int(match[2]), fingerprints[0]


def generate(key, password):
    require(not key.exists(), "Existing key must never be replaced")
    sp.run(["keytool", "-genkeypair", "-alias", ALIAS, "-keyalg", "RSA", "-keysize", "3072",
            "-validity", "10950", "-dname", "CN=MakuGram Owner Test", "-storetype", "PKCS12",
            "-keystore", key, "-storepass:env", "MAKU_LOCAL_PASSWORD"],
           env=dict(os.environ, MAKU_LOCAL_PASSWORD=password), check=True)
    key.chmod(0o600)


def sign(apk, dest, key, password, previous):
    code, _ = inspect(apk)
    require(code > previous.get("version", 0), "Уже подписано или версия ниже предыдущей")
    require(not dest.exists(), "Output exists")
    sp.run(["apksigner", "sign", "--ks", key, "--ks-key-alias", ALIAS,
            "--ks-pass", "stdin", "--v4-signing-enabled", "false", "--out", dest, apk],
           input=password + "\n", text=True, check=True)
    actual, fingerprint = inspect(dest)
    require(actual == code, "Version changed")
    require(not previous or previous["certificate"] == fingerprint, "Подпись не совпала. Установка отменена.")
    return dict(certificate=fingerprint, version=code, sha256=digest(dest))


def download(folder):
    base = "repos/" + REPO + "/actions"
    runs = json.loads(output("gh", "api", base + "/runs?event=push&status=success&branch=port%2F026-forward-without-author&per_page=100"))
    for run in runs["workflow_runs"]:
        if (run["path"] != ".github/workflows/android-debug.yml" or run["head_branch"] != BRANCH
                or "[maku-handset]" not in (run.get("head_commit") or {}).get("message", "")):
            continue
        endpoint = base + "/runs/" + str(run["id"]) + "/artifacts"
        for item in json.loads(output("gh", "api", endpoint))["artifacts"]:
            if item["expired"] or item["name"] not in (
                    "ventrygram-handset-encrypted-" + run["head_sha"],
                    "makugram-handset-encrypted-" + run["head_sha"]):
                continue
            archive = folder / "download.zip"
            with archive.open("xb") as stream:
                sp.run(["gh", "api", base + "/artifacts/" + str(item["id"]) + "/zip"], stdout=stream, check=True)
            require(item.get("digest") == "sha256:" + digest(archive), "GitHub digest mismatch")
            return archive, run["head_sha"], run["id"]
    raise ValueError("Нет доступной проверенной сборки ARM64")


def unpack(folder, archive, revision, run):
    encrypted = folder / "candidate.age"
    with zipfile.ZipFile(archive) as z, encrypted.open("xb") as dst:
        # Seven-day artifacts can predate the repository rename.
        prefix = "VentryGram" if "VentryGram-Android-test.tar.age" in z.namelist() else "MakuGram"
        with z.open(prefix + "-Android-test.tar.age") as src:
            shutil.copyfileobj(src, dst)
    bundle = folder / "candidate.tar"
    sp.run(["age", "-d", "-i", Path.home()/".ssh/makugram_delivery", "-o", bundle, encrypted], check=True)
    apk = folder / "candidate.apk"
    with tarfile.open(bundle) as tar:
        for name, path in [("BUILD_METADATA.json", folder/"meta.json"), (prefix + "-Android-debug.apk", apk)]:
            entry = tar.getmember(name)
            require(entry.isfile(), "Invalid archive entry")
            with tar.extractfile(entry) as src, path.open("xb") as dst:
                shutil.copyfileobj(src, dst)
    m = json.loads((folder/"meta.json").read_text())
    require(m["overlay_commit"] == revision and m["run_id"] == run and m["package"] == PACKAGE
            and m["version_code"] >= 100000 and m["abis"] == ["arm64-v8a"] and m["build_mode"] == "personal-test"
            and m["signing"] == "ephemeral-debug" and m["debuggable"] is True
            and m["apk_sha256"] == digest(apk), "Candidate identity mismatch")
    require(inspect(apk) == (m["version_code"], m["signer_sha256"]), "Wrong incoming signer/version")
    return apk


def local_candidate(root, state):
    code = state.get("version")
    require(type(code) is int and code > 0, "Нет подписанной версии")
    path = root/f"VentryGram-{code}.apk"
    if not path.exists() and not path.is_symlink():
        path = root/f"MakuGram-{code}.apk"
    require(path.is_file() and not path.is_symlink() and digest(path) == state["sha256"],
            "Файл отсутствует или контрольная сумма изменилась")
    require(inspect(path) == (code, state["certificate"]), "Версия или подпись не совпадает")
    return path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--status", action="store_true", help="Verify the last locally signed file offline")
    mode.add_argument("--open", action="store_true", help="Recheck the file and launch Android installer")
    mode.add_argument("--init", action="store_true", help="Create owner key once")
    args = parser.parse_args()
    os.umask(0o077)
    ROOT.mkdir(mode=0o700, exist_ok=True)
    lock = (ROOT/"lock").open("a")
    fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    key, state = ROOT/"owner.p12", ROOT/"state.json"
    previous = json.loads(state.read_text()) if state.exists() else {}
    if args.status or args.open:
        target = local_candidate(ROOT, previous)
        print("Проверен локальный APK", target)
        print("Сертификат SHA-256", previous["certificate"])
        if args.open:
            sp.run(["termux-open", "--view", str(target)], check=True)
        return
    require(key.exists() or (args.init and not previous), "Восстановите ключ из резервной копии. Для первого запуска используйте --init.")
    require(not args.init or not key.exists(), "Ключ уже создан. Запустите без --init.")
    with tempfile.TemporaryDirectory(dir=ROOT) as tmp:
        folder = Path(tmp)
        archive, revision, run = download(folder)
        apk = unpack(folder, archive, revision, run)
        require(inspect(apk)[0] > previous.get("version", 0), "Новой версии нет")
        password = getpass.getpass("Пароль ключа подписи: ")
        if args.init:
            require(len(password) >= 12 and password.isascii() and password.isprintable()
                    and password == getpass.getpass("Повторите пароль: "), "Нужно 12+ латинских символов, цифр или знаков и совпадение паролей")
            generate(key, password)
            print("Сохраните защищённую резервную копию", key)
        signed = folder/"signed.apk"
        result = sign(apk, signed, key, password, previous)
        result.update(commit=revision, run=run)
        target = ROOT / ("VentryGram-" + str(result["version"]) + ".apk")
        require(not target.exists(), "Уже есть локальный файл этой версии")
        signed.rename(target)
        record = folder/"state.json"
        record.write_text(json.dumps(result, indent=2))
        record.replace(state)
        print(target, result)
        print("Открыть установщик:", "python", Path(__file__).resolve(), "--open")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, sp.CalledProcessError, tarfile.TarError, zipfile.BadZipFile) as exc:
        raise SystemExit(str(exc))
