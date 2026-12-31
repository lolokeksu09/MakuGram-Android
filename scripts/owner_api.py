#!/usr/bin/env python3
"""Finalize an owner-only VentryGram APK locally. Never upload this APK to CI."""
import argparse
import getpass
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess as sp
import tempfile
import zipfile

from ventry_build import APP, CERT, VERSION

ENTRY = "assets/ventry/telegram-api-v1"


def encode_pair(identifier, value):
    if (not isinstance(identifier, (int, str)) or not isinstance(value, str)
            or not re.fullmatch(r'[1-9][0-9]{0,9}', str(identifier))
            or int(identifier) > 2147483647 or int(identifier) == 4
            or not re.fullmatch(r'[a-fA-F0-9]{32}', value)
            or value.lower() == '014b35b6184100b085b0d0572f9b5103'):
        raise ValueError('Missing or invalid personal Telegram application configuration')
    return (str(identifier) + '\n' + value).encode('ascii')


def inspect(path, owner):
    cert = sp.check_output(['apksigner', 'verify', '--verbose', '--print-certs', path], text=True)
    if 'Number of signers: 1' not in cert.splitlines():
        raise ValueError('Invalid signature')
    if owner and 'Signer #1 certificate SHA-256 digest: ' + CERT not in cert.splitlines():
        raise ValueError('Unexpected owner signer')
    info = sp.check_output(['aapt', 'dump', 'badging', path], text=True)
    if (not info.startswith("package: name='" + APP + ".web' ") or 'application-debuggable' in info.splitlines()
            or "native-code: 'arm64-v8a'" not in info.splitlines()):
        raise ValueError('Expected standalone VentryGram ARM64')
    return info.splitlines()[0]


def personal_pair(config, previous):
    if previous:
        inspect(previous, True)
        with zipfile.ZipFile(previous) as apk:
            if ENTRY not in apk.namelist() or apk.getinfo(ENTRY).file_size > 43:
                raise ValueError('No previous bundled configuration')
            return encode_pair(*apk.read(ENTRY).decode('ascii').split('\n'))
    if config:
        data = json.loads(config.read_text(encoding="utf-8-sig"))
        return encode_pair(data['api_id'], data['api_hash'])
    return encode_pair(getpass.getpass('Telegram API ID: ').strip(),
                       getpass.getpass('Telegram API hash: ').strip())


def add_pair(base, destination, pair):
    with zipfile.ZipFile(base) as old:
        names = old.namelist()
        if ENTRY in names or len(set(names)) != len(names):
            raise ValueError('Unexpected duplicate or existing configuration')
        if not any(ENTRY.encode() in old.read(n) for n in names if re.fullmatch(r'classes\d*\.dex', n)):
            raise ValueError('Candidate does not support a bundled API pair')
    shutil.copyfile(base, destination)
    with zipfile.ZipFile(destination, 'a') as apk:
        apk.writestr(ENTRY, pair, compress_type=zipfile.ZIP_STORED)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('base', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--sha256', required=True)
    parser.add_argument('--keystore', type=Path, required=True)
    parser.add_argument('--password-file', type=Path)
    group = parser.add_mutually_exclusive_group()
    group.add_argument('--config', type=Path)
    group.add_argument('--previous', type=Path)
    args = parser.parse_args()
    if os.environ.get('GITHUB_ACTIONS') or os.environ.get('CI'):
        raise ValueError('Owner packaging is local only')
    if args.output.exists() or args.output.is_symlink():
        raise ValueError('Output exists')
    os.umask(0o077)
    with tempfile.TemporaryDirectory(dir=args.output.parent) as tmp:
        base, prepared, aligned, final = [Path(tmp) / (s+'.apk') for s in ('base','prepared','aligned','final')]
        shutil.copyfile(args.base, base)
        with base.open('rb') as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != args.sha256:
                raise ValueError('Unverified base APK')
        metadata = inspect(base, False)
        if "versionName='" + VERSION + "'" not in metadata:
            raise ValueError('Wrong version')
        pair = personal_pair(args.config, args.previous)
        add_pair(base, prepared, pair)
        sp.run(['zipalign', '-P', '16', '4', prepared, aligned], check=True)
        password = ['--ks-pass','file:' + str(args.password_file)] if args.password_file else []
        sp.run(['apksigner','sign','--ks',args.keystore,'--ks-key-alias','ventrygram',
                *password,'--v1-signer-name','CERT','--v4-signing-enabled','false','--out',final,aligned], check=True)
        if inspect(final, True) != metadata:
            raise ValueError('Changed manifest')
        sp.run(['zipalign','-c','-P','16','4',final],check=True)
        with zipfile.ZipFile(final) as result, zipfile.ZipFile(base) as source:
            if result.namelist().count(ENTRY) != 1 or result.read(ENTRY) != pair:
                raise ValueError('Embedded data mismatch')
            if set(result.namelist()) != set(source.namelist()) | {ENTRY}:
                raise ValueError('Unexpected APK entries')
            for name in source.namelist():
                if name not in {'META-INF/CERT.SF','META-INF/CERT.RSA','META-INF/MANIFEST.MF'}:
                    if source.read(name) != result.read(name):
                        raise ValueError('Changed payload')
        with final.open('rb') as src, args.output.open('xb') as dst:
            shutil.copyfileobj(src, dst)
    print('Verified private VentryGram APK with embedded Telegram application configuration.')


if __name__ == '__main__':
    try:
        main()
    except (ValueError, KeyError, TypeError, OSError, sp.CalledProcessError, zipfile.BadZipFile):
        raise SystemExit('Private packaging failed. Check the input, developer settings and signing files.')
