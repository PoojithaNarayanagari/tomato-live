# Architecture

One Spring Boot deployable with controller, service, model, security and repository packages.

## Dispatch
When an order becomes READY it is queued on a single-threaded scheduled executor, outside the HTTP request.
The worker finds riders near the restaurant with Redis GEOSEARCH and offers the order to one at a time.
An offer lasts 30 seconds; then it expires and the next rider is tried. If nobody is free, it retries.

## No double assignment
Offer creation, acceptance, expiry and status changes run inside one lock on the store.
Accept checks offer state, order state and rider capacity together. A late accept gets 409.
Pending offers count towards capacity. This guarantee holds for a single instance only.

## Locations
Each ping is one Redis GEOADD plus an in-memory last-seen time. Riders silent for 60 seconds are offline
and are removed from the GEO set. Dispatch checks liveness in memory, not with a Redis call per candidate.
100 riders pinging every 5 seconds is about 20 writes per second.
To scale past one instance, last-seen would move back to Redis (a sorted set), and the GEO key
could be split by city or zone.

## Payments
HMAC-SHA256 signature, 5 minute timestamp window, constant-time comparison, amount check,
and event ids stored in Redis so replays have no effect. Restaurants cannot accept unpaid orders.

## ETA
Straight-line distance at 8 m/s, via the restaurant until pickup.

## Next steps
Move state to PostgreSQL with row locks, use a durable queue, add LLM tool calls for support.
