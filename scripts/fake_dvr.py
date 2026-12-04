#!/usr/bin/env python3
"""A stand-in recorder for testing the Cameras screen without real hardware.

Serves a raw H.264 file (Annex B) over RTSP with digest sign-in, using the
CP Plus / Dahua stream address. Listens on this computer only; reach it from a
TV with:  adb reverse tcp:8554 tcp:8554   then enter 127.0.0.1:8554 on the TV.

Make a sample on a TV:  adb shell screenrecord --output-format=h264 \
    --size 704x396 --time-limit 20 /sdcard/sample.h264
"""
import base64, hashlib, re, socket, struct, sys, threading, time

USER, PASSWORD = "viewer", "test-only-4821"   # test values for this fake only
REALM, NONCE, FPS = "fake-dvr", "0f1e2d3c4b5a6978", 15


def md5(s):
    return hashlib.md5(s.encode()).hexdigest()


def units(path):
    data = open(path, "rb").read()
    return [u.rstrip(b"\0") for u in re.split(b"\x00\x00\x01", data) if u.rstrip(b"\0")]


def stream(conn, nals, stop):
    seq, ts, mtu = 0, 0, 1300
    def packet(payload, marker):
        nonlocal seq
        rtp = struct.pack("!BBHII", 0x80, 96 | (0x80 if marker else 0), seq & 0xFFFF, ts, 7) + payload
        conn.sendall(b"$\x00" + struct.pack("!H", len(rtp)) + rtp)
        seq += 1
    try:
        while not stop.is_set():
            for nal in nals:
                if stop.is_set():
                    return
                picture = nal[0] & 31 in (1, 5)
                if len(nal) <= mtu:
                    packet(nal, picture)
                else:
                    body, first = nal[1:], True
                    while body:
                        piece, body = body[:mtu], body[mtu:]
                        head = (0x80 if first else 0) | (0 if body else 0x40) | (nal[0] & 31)
                        packet(bytes([(nal[0] & 0xE0) | 28, head]) + piece, picture and not body)
                        first = False
                if picture:
                    ts = (ts + 90000 // FPS) & 0xFFFFFFFF
                    time.sleep(1 / FPS)
    except OSError:
        pass


def serve(conn, nals):
    stop, buffer, channel = threading.Event(), b"", "?"
    try:
        while True:
            while b"\r\n\r\n" not in buffer:
                data = conn.recv(4096)
                if not data:
                    return
                buffer += data
            raw, buffer = buffer.split(b"\r\n\r\n", 1)
            lines = raw.decode().split("\r\n")
            method, uri = lines[0].split()[:2]
            headers = dict(l.split(": ", 1) for l in lines[1:] if ": " in l)
            def reply(status, extra="", body=""):
                length = f"Content-Length: {len(body)}\r\n" if body else ""
                conn.sendall(f"RTSP/1.0 {status}\r\nCSeq: {headers.get('CSeq')}\r\n{extra}{length}\r\n{body}".encode())
            auth = dict(re.findall(r'(\w+)="([^"]*)"', headers.get("Authorization", "")))
            right = md5(f"{md5(f'{USER}:{REALM}:{PASSWORD}')}:{NONCE}:{md5(f'{method}:' + auth.get('uri', ''))}")
            if auth.get("response") != right or auth.get("username") != USER:
                if auth:
                    print("refused sign-in", flush=True)
                reply("401 Unauthorized", f'WWW-Authenticate: Digest realm="{REALM}", nonce="{NONCE}"\r\n')
                continue
            if method == "DESCRIBE":
                m = re.search(r"/cam/realmonitor\?channel=(\d+)&subtype=(\d)", uri)
                if not m or int(m[1]) > 16:
                    reply("404 Not Found")
                    continue
                channel = f"channel {m[1]} subtype {m[2]}"
                sets = ",".join(base64.b64encode(next(n for n in nals if n[0] & 31 == t)).decode() for t in (7, 8))
                sdp = ("v=0\r\ns=fake\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\n"
                       f"a=fmtp:96 packetization-mode=1;sprop-parameter-sets={sets}\r\na=control:trackID=0\r\n")
                reply("200 OK", f"Content-Base: {uri}/\r\nContent-Type: application/sdp\r\n", sdp)
            elif method == "SETUP":
                reply("200 OK", "Session: 4821;timeout=20\r\nTransport: RTP/AVP/TCP;interleaved=0-1\r\n")
            elif method == "PLAY":
                reply("200 OK", "Session: 4821\r\n")
                print("playing", channel, flush=True)
                threading.Thread(target=stream, args=(conn, nals, stop), daemon=True).start()
            # keep-alives are accepted silently: a reply could split a video packet
    except OSError:
        pass
    finally:
        stop.set()
        conn.close()
        print("closed", channel, flush=True)


if __name__ == "__main__":
    nals = units(sys.argv[1])
    server = socket.create_server(("127.0.0.1", 8554))
    print(f"fake recorder on 127.0.0.1:8554 with {len(nals)} units", flush=True)
    while True:
        threading.Thread(target=serve, args=(server.accept()[0], nals), daemon=True).start()
