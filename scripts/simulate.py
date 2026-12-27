#!/usr/bin/env python3
"""Load test: 100 moving riders and 200 orders. Needs EVAL_ENABLED=true. Standard library only.

    python scripts/simulate.py --base http://localhost:8089
"""
import argparse, hashlib, hmac, json, random, sys, threading, time, urllib.request, uuid
from concurrent.futures import ThreadPoolExecutor

parser = argparse.ArgumentParser()
parser.add_argument("--base", default="http://localhost:8089")
parser.add_argument("--secret", default="whsec_aiopen_r2_test")
parser.add_argument("--riders", type=int, default=100)
parser.add_argument("--orders", type=int, default=200)
parser.add_argument("--timeout", type=int, default=300)
args = parser.parse_args()
LAT, LNG = 12.9716, 77.5946


def call(method, path, token=None, body=None, headers=None, raw=None):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    head = {"Content-Type": "application/json", **(headers or {})}
    if token:
        head["Authorization"] = "Bearer " + token
    request = urllib.request.Request(args.base + path, data=data, headers=head, method=method)
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.loads(response.read() or b"{}")


actors = call("POST", "/api/eval/actors", body={
    "riders": args.riders, "restaurants": 10, "customers": 20,
    "near": {"lat": LAT, "lng": LNG}, "rider_capacity": 2})

lock = threading.Lock()
stop = threading.Event()
assigned, carrying, delivered, violations, errors = {}, {}, set(), [], []


def ride(rider):
    base = "/api/riders/" + rider["id"]
    token, held, last_ping = rider["token"], [], 0.0
    lat, lng = LAT + random.uniform(-.01, .01), LNG + random.uniform(-.01, .01)
    while not stop.is_set():
        try:
            if time.time() - last_ping >= 5:
                lat += random.uniform(-.0005, .0005)
                lng += random.uniform(-.0005, .0005)
                call("POST", base + "/location", token, {"lat": lat, "lng": lng})
                last_ping = time.time()
            if held:
                order_id = held.pop(0)
                call("POST", f"/api/orders/{order_id}/status", token, {"status": "PICKED_UP"})
                time.sleep(1)
                with lock:
                    carrying[rider["id"]] -= 1
                call("POST", f"/api/orders/{order_id}/status", token, {"status": "DELIVERED"})
                with lock:
                    delivered.add(order_id)
            for offer in call("GET", base + "/offers", token)["offers"]:
                try:
                    call("POST", f"{base}/offers/{offer['offer_id']}/accept", token, {})
                except urllib.error.HTTPError as error:
                    if error.code == 409:
                        continue
                    raise
                with lock:
                    order_id = offer["order_id"]
                    if order_id in assigned:
                        violations.append(f"order {order_id} assigned twice")
                    assigned[order_id] = rider["id"]
                    carrying[rider["id"]] = carrying.get(rider["id"], 0) + 1
                    if carrying[rider["id"]] > rider["capacity"]:
                        violations.append(f"rider {rider['id']} over capacity")
                    held.append(order_id)
        except Exception as error:
            errors.append(f"rider: {error}")
        stop.wait(1)


def place(index):
    customer = random.choice(actors["customers"])
    restaurant = random.choice(actors["restaurants"])
    order = call("POST", "/api/orders", customer["token"], {
        "restaurantId": restaurant["id"], "total": 250,
        "lat": LAT + random.uniform(-.02, .02), "lng": LNG + random.uniform(-.02, .02)},
        {"Idempotency-Key": str(uuid.uuid4())})
    event = json.dumps({"id": "evt-" + str(uuid.uuid4()), "type": "payment.succeeded",
                        "data": {"order_id": order["id"], "amount": 250}}).encode()
    stamp = str(int(time.time()))
    digest = hmac.new(args.secret.encode(), stamp.encode() + b"." + event, hashlib.sha256).hexdigest()
    call("POST", "/api/payments/webhook", raw=event, headers={"X-Signature": f"t={stamp},v1={digest}"})
    for status in ("ACCEPTED", "READY"):
        call("POST", f"/api/orders/{order['id']}/status", restaurant["token"], {"status": status})


started = time.time()
threads = [threading.Thread(target=ride, args=(r,), daemon=True) for r in actors["riders"]]
for thread in threads:
    thread.start()
with ThreadPoolExecutor(10) as pool:
    for future in [pool.submit(place, i) for i in range(args.orders)]:
        try:
            future.result()
        except Exception as error:
            errors.append(f"order: {error}")
while len(delivered) < args.orders and time.time() - started < args.timeout:
    time.sleep(1)
stop.set()
for thread in threads:
    thread.join(timeout=5)

print(f"delivered {len(delivered)}/{args.orders} in {time.time() - started:.0f}s")
print(f"assignment violations: {len(violations)}, request errors: {len(errors)}")
for line in (violations + errors)[:10]:
    print("  " + line)
sys.exit(0 if not violations and len(delivered) == args.orders else 1)
