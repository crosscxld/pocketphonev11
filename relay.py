#!/usr/bin/env python3
"""Pocket Phone relay. Run: python3 relay.py YOUR_GROUP_CODE [port]"""
import asyncio, json, os, sys

CODE = sys.argv[1] if len(sys.argv) > 1 else sys.exit(__doc__)
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 25599
users = {}
queue = json.load(open("queue.json")) if os.path.exists("queue.json") else {}

def save():
    with open("queue.json", "w") as f:
        json.dump(queue, f)

def send(writer, msg):
    # drop live audio/video for slow connections instead of piling it up
    if msg["t"] in ("audio", "video") and writer.transport.get_write_buffer_size() > 200_000:
        return
    writer.write((json.dumps(msg) + "\n").encode())

def presence():
    for w in users.values():
        send(w, {"t": "online", "names": list(users)})

async def handle(reader, writer):
    name = None
    try:
        hello = json.loads(await asyncio.wait_for(reader.readline(), 10))
        if hello.get("key") != CODE or hello.get("name") in users:
            return
        name = str(hello["name"])
        users[name] = writer
        for m in queue.pop(name.lower(), []):
            send(writer, m)
        save()
        presence()
        while line := await reader.readline():
            m = json.loads(line)
            m["from"] = name
            to = m.get("to")
            if to in users:
                send(users[to], m)
            elif to and m["t"] == "msg":
                q = queue.setdefault(to.lower(), [])
                q.append(m)
                del q[:-100]
                save()
            elif not to and m["t"] == "post":
                for other, w in users.items():
                    if other != name:
                        send(w, m)
    except (ValueError, KeyError, OSError, asyncio.TimeoutError):
        pass
    finally:
        if name and users.get(name) is writer:
            del users[name]
            presence()
        writer.close()

async def main():
    server = await asyncio.start_server(handle, "0.0.0.0", PORT, limit=2_000_000)
    print("Relay listening on port", PORT)
    async with server:
        await server.serve_forever()

asyncio.run(main())
