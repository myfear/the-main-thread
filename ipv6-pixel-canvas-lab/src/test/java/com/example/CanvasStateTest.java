package com.example;

import static com.example.Fixtures.CYAN;
import static com.example.Fixtures.PINK;
import static com.example.Fixtures.request;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;

import org.junit.jupiter.api.Test;

class CanvasStateTest {
    @Test
    void lastColorWinsAndSnapshotHasTheSameSequence() {
        var state = new CanvasState();
        assertNull(state.advance());
        assertEquals(0, ByteBuffer.wrap(state.snapshot()).getLong(1));
        state.receive(request(PINK), 60);
        state.receive(request(new Pixel(10, 20, CYAN.argb())), 60);
        var delta = ByteBuffer.wrap(state.advance());
        int index = 20 * 128 + 10;
        assertEquals(21, delta.capacity());
        assertEquals(1, delta.get());
        assertEquals(1, delta.getLong());
        assertEquals(index, delta.getInt());
        assertEquals(index, delta.getInt());
        assertEquals(CYAN.argb(), delta.getInt());
        assertTrue(state.counts().contains("applied=2\ncoalesced=1"));
        var snapshot = ByteBuffer.wrap(state.snapshot());
        assertEquals(32781, snapshot.capacity());
        assertEquals(1, snapshot.getLong(1));
        assertEquals(CYAN.argb(), snapshot.getInt(13 + 4 * index));
        assertNull(state.advance());
    }

    @Test
    void queueNeverGrowsPastTheConfiguredLimit() {
        var state = new CanvasState();
        for (int i = 0; i < CanvasState.CAPACITY + 1; i++) {
            state.receive(request(PINK), 60);
        }
        assertEquals(21, state.advance().length);
        assertTrue(state.counts().contains("applied=256\ncoalesced=255\ndropped=1"));
        state.receive(request(CYAN), 60);
        assertEquals(2, ByteBuffer.wrap(state.advance()).getLong(1));
    }
}
