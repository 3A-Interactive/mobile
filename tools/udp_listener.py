import json
import socket
import time

sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
sock.bind(("0.0.0.0", 9000))
print("Listening for Gyroslash UDP on port 9000")
last_report = time.monotonic()
samples = 0

while True:
    data, address = sock.recvfrom(4096)
    message = json.loads(data.decode("utf-8"))
    if message.get("type") == "hello":
        sock.sendto(b'{"type":"ack"}', address)
        print(f"Connected: {message.get('device', 'phone')} at {address}")
    elif message.get("type") == "s":
        samples += 1
    elif message.get("type") == "recenter":
        print("Phone recentered")
    now = time.monotonic()
    if now - last_report >= 1:
        print(f"{samples} sensor packets/s")
        samples = 0
        last_report = now
