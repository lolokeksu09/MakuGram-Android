#!/usr/bin/env python3
"""Bounded retry for the observed Maven Central HTTP 429 failure only."""
import os
import pathlib
import re
import subprocess
import sys
import time

RATE_LIMIT = re.compile(r"Received status code 429 from server: Too Many Requests")
MAVEN_CENTRAL = ("https://repo.maven.apache.org/maven2/",
                 "https://maven-central.storage-download.googleapis.com/maven2/")
BACKOFF = (90, 180)


def run_attempt(command):
    with subprocess.Popen(command, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, text=True,
                          errors="replace", bufsize=1) as proc:
        rate_limited = False
        central = False
        for line in proc.stdout:
            print(line, end="", flush=True)
            rate_limited |= bool(RATE_LIMIT.search(line))
            central |= any(url in line for url in MAVEN_CENTRAL)
        return proc.wait(), rate_limited and central


def run(command, attempt=run_attempt, sleep=time.sleep, mirror_init=None):
    original = list(command)
    command = original
    for index in range(len(BACKOFF) + 1):
        status, limited = attempt(command)
        if status == 0:
            return 0
        if not limited or index == len(BACKOFF):
            return status
        delay = BACKOFF[index]
        print(f"Maven Central rate limit: retry {index + 2} after {delay}s.", flush=True)
        sleep(delay)
        if mirror_init and index == 0:
            command = original + ["--init-script", str(mirror_init)]
            print("Retry using documented Google Cloud Maven Central mirror.", flush=True)


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit("Usage: gradle_network_retry.py COMMAND [ARGS...]")
    mirror = os.environ.get("MAKU_CENTRAL_MIRROR_INIT")
    if mirror and not pathlib.Path(mirror).is_file():
        raise SystemExit("Configured mirror init script is missing")
    raise SystemExit(run(sys.argv[1:], mirror_init=mirror))
