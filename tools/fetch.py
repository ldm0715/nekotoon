#!/usr/bin/env python3
"""Low-frequency HTTP fetcher with proxy support, for wnacg API/website recon.

Deliberately conservative: one request at a time, a fixed delay between
requests, and a descriptive User-Agent. Not a scraper -- a probe.

Usage:
    python tools/fetch.py <url> [--proxy 127.0.0.1:7890] [--max 4000] [--save out.html]
"""
import argparse
import ssl
import sys
import time
import urllib.error
import urllib.request

DEFAULT_PROXY = "http://127.0.0.1:7890"
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

_last = [0.0]


def build_opener(proxy=None):
    handlers = []
    if proxy:
        handlers.append(urllib.request.ProxyHandler({"http": proxy, "https": proxy}))
    else:
        handlers.append(urllib.request.ProxyHandler({}))  # ignore env proxies
    ctx = ssl.create_default_context()
    handlers.append(urllib.request.HTTPSHandler(context=ctx))
    return urllib.request.build_opener(*handlers)


def get(url, proxy=None, delay=3.0, timeout=25):
    """Fetch a URL, enforcing a minimum gap between calls."""
    wait = delay - (time.time() - _last[0])
    if wait > 0:
        time.sleep(wait)
    _last[0] = time.time()

    req = urllib.request.Request(url, headers={
        "User-Agent": UA,
        "Accept": "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
        "Accept-Language": "zh-TW,zh;q=0.9,en;q=0.8",
    })
    try:
        with build_opener(proxy).open(req, timeout=timeout) as r:
            return r.status, dict(r.headers), r.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()
    except Exception as e:
        return None, {}, f"{type(e).__name__}: {e}".encode()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("url")
    ap.add_argument("--proxy", default=DEFAULT_PROXY, help="'' to go direct")
    ap.add_argument("--max", type=int, default=4000)
    ap.add_argument("--save")
    a = ap.parse_args()

    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    status, headers, body = get(a.url, a.proxy or None)
    print(f"URL    : {a.url}")
    print(f"PROXY  : {a.proxy or 'direct'}")
    print(f"STATUS : {status}")
    for k in ("Content-Type", "Content-Length", "Server", "Location", "Set-Cookie"):
        if k in headers:
            print(f"  {k}: {headers[k]}")
    print(f"BYTES  : {len(body)}")
    if a.save:
        with open(a.save, "wb") as f:
            f.write(body)
        print(f"SAVED  : {a.save}")
    print("-" * 60)
    print(body[:a.max].decode("utf-8", "replace"))


if __name__ == "__main__":
    main()
