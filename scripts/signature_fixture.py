"""Reproduce the exact signed APK on a disposable emulator with public signature data only.

The APK payload comes from a digest-pinned CI artifact. Android Build Tools 36.0.0
canonicalize its ZIP layout using a disposable local signer. Only public signature
records differ. Require both the owner's output digest and pinned signing identity.
"""
import base64
import hashlib
from pathlib import Path
import struct
import subprocess as sp
import tempfile
import zipfile


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def records(path):
    with zipfile.ZipFile(path) as archive:
        sf, rsa, manifest = archive.infolist()[-3:]
        if [f.filename for f in (sf, rsa, manifest)] != [
            'META-INF/CERT.SF', 'META-INF/CERT.RSA', 'META-INF/MANIFEST.MF'
        ]:
            raise ValueError('Unexpected APK signature layout')
        directory = archive.start_dir
    body = path.read_bytes()
    name, extra = struct.unpack_from('<HH', body, manifest.header_offset + 26)
    block = manifest.header_offset + 30 + name + extra + manifest.compress_size
    tail = len(body) - 22
    if body[tail:tail+4] != b'PK\x05\x06':
        raise ValueError('Unsupported APK trailer')
    for _ in range(3):
        tail = body.rindex(b'PK\x01\x02', directory, tail)
    return (body[:rsa.header_offset], body[rsa.header_offset:manifest.header_offset],
            body[manifest.header_offset:block], body[block:directory],
            body[directory:tail], body[tail:])


def public_records(path):
    parts = records(path)
    return [base64.b64encode(parts[i]).decode('ascii') for i in [1, 3, 5]]


def replay(canonical, public, target, expected):
    if len(public) != 3 or sum(map(len, public)) > 65536:
        raise ValueError('Invalid signature record lengths')
    parts = list(records(canonical))
    for pos, encoded in zip([1, 3, 5], public):
        parts[pos] = base64.b64decode(encoded, validate=True)
    with target.open('xb') as stream:
        stream.writelines(parts)
    if digest(target) != expected:
        raise ValueError('Reproduced APK differs from owner-signed output')


def reproduce(source, data, target):
    if digest(source) != data['sha256']:
        raise ValueError('Unexpected source digest')
    with tempfile.TemporaryDirectory() as work:
        fixture = Path(work) / 'layout.p12'
        canonical = Path(work) / 'layout.apk'
        sp.run(['keytool', '-genkeypair', '-keystore', str(fixture), '-storetype', 'PKCS12',
                '-storepass', 'changeit', '-alias', 'fixture', '-keyalg', 'RSA', '-keysize', '2048',
                '-validity', '1', '-dname', 'CN=Disposable'], check=True)
        sp.run(['apksigner', 'sign', '--ks', str(fixture), '--ks-pass', 'pass:changeit',
                '--v1-signer-name', 'CERT', '--v4-signing-enabled', 'false', '--out', str(canonical),
                str(source)], check=True)
        replay(canonical, data['signature'], target, data['signed_sha256'])
