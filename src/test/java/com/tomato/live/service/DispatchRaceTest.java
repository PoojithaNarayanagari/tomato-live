package com.tomato.live.service;

import com.tomato.live.model.Offer;
import com.tomato.live.model.Order;
import com.tomato.live.model.OrderStatus;
import com.tomato.live.model.Rider;
import com.tomato.live.repository.InMemoryStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Races on offer acceptance. Needs no Redis and no Spring context. */
class DispatchRaceTest {

    private final InMemoryStore store = new InMemoryStore();
    private final DispatchService dispatch =
            new DispatchService(store, null, new TrackingService(store, null));

    @AfterEach
    void stop() {
        dispatch.stop();
    }

    @Test
    void sameOfferAcceptedInParallelSucceedsOnce() throws Exception {
        rider("r1", 2);
        order("o1");
        offer("f1", "o1", "r1", 30);
        List<Callable<Boolean>> calls = new ArrayList<>();
        for (int i = 0; i < 50; i++) calls.add(() -> dispatch.acceptOffer("r1", "f1"));

        assertEquals(1, winners(calls));
        assertEquals(1, store.riders.get("r1").getActiveOrders());
    }

    @Test
    void oneOrderNeverGetsTwoRiders() throws Exception {
        order("o1");
        List<Callable<Boolean>> calls = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            String n = String.valueOf(i);
            rider("r" + n, 2);
            offer("f" + n, "o1", "r" + n, 30);
            calls.add(() -> dispatch.acceptOffer("r" + n, "f" + n));
        }

        assertEquals(1, winners(calls));
    }

    @Test
    void riderNeverExceedsCapacity() throws Exception {
        rider("r1", 2);
        List<Callable<Boolean>> calls = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            String n = String.valueOf(i);
            order("o" + n);
            offer("f" + n, "o" + n, "r1", 30);
            calls.add(() -> dispatch.acceptOffer("r1", "f" + n));
        }

        assertEquals(2, winners(calls));
        assertEquals(2, store.riders.get("r1").getActiveOrders());
    }

    @Test
    void lateAcceptIsRejected() {
        rider("r1", 2);
        order("o1");
        offer("f1", "o1", "r1", -1);

        assertFalse(dispatch.acceptOffer("r1", "f1"));
    }

    private long winners(List<Callable<Boolean>> calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            long won = 0;
            for (Future<Boolean> result : pool.invokeAll(calls)) {
                if (result.get()) won++;
            }
            return won;
        } finally {
            pool.shutdown();
        }
    }

    private void rider(String id, int capacity) {
        store.riders.put(id, new Rider(id, "", capacity));
    }

    private void order(String id) {
        Order order = new Order();
        order.setId(id);
        order.setStatus(OrderStatus.READY);
        store.orders.put(id, order);
    }

    private void offer(String id, String orderId, String riderId, int seconds) {
        store.offers.put(id, new Offer(id, orderId, riderId, Instant.now().plusSeconds(seconds)));
    }
}
