#!/usr/bin/env python3
"""Package a local VentryGram update. Never upload a personalized APK to CI.

The signer-bound envelope avoids plaintext in the archive. The offline client
necessarily carries everything it needs to open it, so this is not a vault.
"""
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

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from ventry_build import APP, CERT, VERSION

ENTRY = "assets/ventry/telegram-api-v2"
LEGACY = "assets/ventry/telegram-api-v1"
MATERIAL = "VentryBuildMaterial"
PAIR_SIZE = 43


def encode_pair(identifier, value):
    if (not isinstance(identifier, (int, str)) or not isinstance(value, str)
            or not re.fullmatch(r'[1-9][0-9]{0,9}', str(identifier))
            or int(identifier) > 2147483647 or int(identifier) == 4
            or not re.fullmatch(r'[a-fA-F0-9]{32}', value)
            or value.lower() == '014b35b6184100b085b0d0572f9b5103'):
        raise ValueError('Missing or invalid personal Telegram application configuration')
    return (str(identifier) + '\n' + value).encode('ascii')


def aad(code):
    return f'VentryGram/v2\n{APP}.web\n{VERSION}\n{code}\n'.encode() + bytes.fromhex(CERT)


def seal_pair(pair, key, code):
    if len(key) != 32 or not 34 <= len(pair) <= PAIR_SIZE or pair.count(b'\n') != 1:
        raise ValueError('Invalid application configuration')
    encode_pair(*pair.decode('ascii').split('\n'))
    nonce = os.urandom(12)
    return nonce + AESGCM(key).encrypt(nonce, pair.ljust(PAIR_SIZE, b'\0'), aad(code))


def material_dex(key, parent):
    """Compile the per-package material as ordinary signed multidex, never a runtime download."""
    with tempfile.TemporaryDirectory(dir=parent) as tmp:
        work = Path(tmp)
        source = work / (MATERIAL + '.java')
        literal = ','.join(str(b if b < 128 else b - 256) for b in key)
        source.write_text('package org.telegram.ventrygram;\n'
                          f'public final class {MATERIAL} {{\n'
                          f'    private {MATERIAL}() {{}}\n'
                          '    public static byte[] key() { return new byte[]{' + literal + '}; }\n'
                          '}\n', encoding='ascii')
        # A compiler diagnostic could include source lines. Do not copy it to a build log.
        sp.run(['javac', '--release', '8', '-g:none', '-proc:none', source],
               check=True, capture_output=True)
        sp.run(['d8', '--release', '--min-api', '23', '--output', work, source.with_suffix('.class')],
               check=True, capture_output=True)
        dex = (work / 'classes.dex').read_bytes()
        if not dex.startswith(b'dex\n') or b'Lorg/telegram/ventrygram/VentryBuildMaterial;' not in dex:
            raise ValueError('Invalid material class')
        return dex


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
        if "versionName='3.0.2'" not in inspect(previous, True):
            raise ValueError('Only a signed 3.0.2 owner APK can be migrated')
        with zipfile.ZipFile(previous) as apk:
            names = apk.namelist()
            if (len(set(names)) != len(names) or ENTRY in names or LEGACY not in names
                    or not 34 <= apk.getinfo(LEGACY).file_size <= PAIR_SIZE):
                raise ValueError('No previous bundled configuration')
            return encode_pair(*apk.read(LEGACY).decode('ascii').split('\n'))
    if config:
        data = json.loads(config.read_text(encoding="utf-8-sig"))
        return encode_pair(data['api_id'], data['api_hash'])
    return encode_pair(getpass.getpass('Telegram API ID: ').strip(),
                       getpass.getpass('Telegram API hash: ').strip())


def add_pair(base, destination, sealed, material):
    with zipfile.ZipFile(base) as old:
        names = old.namelist()
        if ENTRY in names or LEGACY in names or len(set(names)) != len(names):
            raise ValueError('Unexpected duplicate or existing configuration')
        dex = {n for n in names if re.fullmatch(r'classes\d*\.dex', n)}
        if dex != {'classes.dex'} | {f'classes{i}.dex' for i in range(2, len(dex) + 1)}:
            raise ValueError('Unexpected multidex layout')
        if not any(ENTRY.encode() in old.read(n) for n in dex):
            raise ValueError('Candidate does not support the protected configuration')
        extra = f'classes{len(dex)+1}.dex'
    shutil.copyfile(base, destination)
    with zipfile.ZipFile(destination, 'a') as apk:
        apk.writestr(extra, material, compress_type=zipfile.ZIP_STORED)
        apk.writestr(ENTRY, sealed, compress_type=zipfile.ZIP_STORED)
    return extra


def verify_payload(base, final, pair, key, code, extra, material):
    digest = pair.split(b'\n')[1]
    needles = {pair, digest.lower(), digest.upper()}
    needles.update(n.decode('ascii').encode('utf-16le') for n in tuple(needles))
    with zipfile.ZipFile(final) as result, zipfile.ZipFile(base) as source:
        names = result.namelist()
        if (len(names) != len(set(names)) or LEGACY in names
                or set(names) != set(source.namelist()) | {ENTRY, extra}):
            raise ValueError('Unexpected APK entries')
        sealed = result.read(ENTRY)
        if len(sealed) != 12 + PAIR_SIZE + 16 or result.read(extra) != material:
            raise ValueError('Invalid configuration layout')
        if AESGCM(key).decrypt(sealed[:12], sealed[12:], aad(code)) != pair.ljust(PAIR_SIZE, b'\0'):
            raise ValueError('Configuration verification failed')
        for name in names:
            data = result.read(name)
            if any(token in data for token in needles):
                raise ValueError('Unprotected developer configuration in payload')
            if name not in {extra, ENTRY, 'META-INF/CERT.SF', 'META-INF/CERT.RSA', 'META-INF/MANIFEST.MF'}:
                if source.read(name) != data:
                    raise ValueError('Changed payload')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('base', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--sha256', required=True)
    parser.add_argument('--keystore', type=Path, required=True)
    parser.add_argument('--password-file', type=Path)
    group = parser.add_mutually_exclusive_group()
    group.add_argument('--config', type=Path)
    group.add_argument('--previous', type=Path, help='Migrate from an owner-signed 3.0.2 APK only')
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
        version_code = re.search(r"\bversionCode='([1-9][0-9]*)'", metadata)
        if not version_code or "versionName='" + VERSION + "'" not in metadata:
            raise ValueError('Wrong version')
        code = int(version_code[1])
        pair = personal_pair(args.config, args.previous)
        key = AESGCM.generate_key(bit_length=256)
        material = material_dex(key, tmp)
        extra = add_pair(base, prepared, seal_pair(pair, key, code), material)
        sp.run(['zipalign', '-P', '16', '4', prepared, aligned], check=True)
        password = ['--ks-pass','file:' + str(args.password_file)] if args.password_file else []
        sp.run(['apksigner','sign','--ks',args.keystore,'--ks-key-alias','ventrygram',
                *password,'--v1-signer-name','CERT','--v4-signing-enabled','false','--out',final,aligned], check=True)
        if inspect(final, True) != metadata:
            raise ValueError('Changed manifest')
        sp.run(['zipalign','-c','-P','16','4',final],check=True)
        verify_payload(base, final, pair, key, code, extra, material)
        with final.open('rb') as src, args.output.open('xb') as dst:
            shutil.copyfileobj(src, dst)
    print('Verified private VentryGram APK with embedded Telegram application configuration.')


if __name__ == '__main__':
    try:
        main()
    except (InvalidTag, ValueError, KeyError, TypeError, OSError, sp.CalledProcessError, zipfile.BadZipFile):
        raise SystemExit('Private packaging failed. Check the input, developer settings and signing files.')
