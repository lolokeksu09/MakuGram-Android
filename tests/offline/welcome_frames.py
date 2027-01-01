"""Reassemble unmodified UiAutomation screenshots from the test runner status channel."""
import base64
import hashlib
from pathlib import Path
import struct
import sys


def collect(status, directory):
    frames = {str(i): '' for i in range(1,4)}
    for line in status.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: frame="):
            page, offset, value = line.split('=',1)[1].split('/',2)
            if int(offset) != len(frames[page]):
                raise ValueError('Missing or duplicated frame chunk')
            frames[page] += value
    if "INSTRUMENTATION_RESULT: welcome=PASS" not in status or "INSTRUMENTATION_CODE: -1" not in status:
        for line in status.splitlines():
            if 'frame=' not in line:
                print(line[:200])
        raise ValueError('Welcome check did not finish')
    images = [base64.b64decode(v, validate=True) for v in frames.values()]
    if len(set(images)) != len(frames):
        raise ValueError('Expected three different welcome frames')
    for n, data in enumerate(images, 1):
        if (not data.startswith(b'\x89PNG\r\n\x1a\n') or not data.endswith(b'IEND\xaeB`\x82')
                or struct.unpack('>II', data[16:24]) != (1080,1920)):
            raise ValueError('Incomplete welcome screenshot')
        with (directory / f'intro-{n:02}.png').open('xb') as f:
            f.write(data)
        print('Welcome page', n, hashlib.sha256(data).hexdigest())


if __name__ == '__main__':
    collect(Path(sys.argv[1]).read_text(), Path(sys.argv[2]))
