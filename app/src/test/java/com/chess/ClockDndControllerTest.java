package com.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.chess.clock.util.ClockDndController;

import org.junit.Test;

public class ClockDndControllerTest {

    private static class FakeDndBackend implements ClockDndController.DndBackend {
        boolean supported = true;
        boolean accessGranted = true;
        boolean activateResult = true;
        boolean deactivateResult = true;
        int activateCalls;
        int deactivateCalls;

        @Override
        public boolean isSupported() {
            return supported;
        }

        @Override
        public boolean isAccessGranted() {
            return accessGranted;
        }

        @Override
        public boolean activate() {
            activateCalls++;
            return activateResult;
        }

        @Override
        public boolean deactivate() {
            deactivateCalls++;
            return deactivateResult;
        }
    }

    @Test
    public void activatesOnlyWhenSettingRunningResumedAndPermitted() {
        FakeDndBackend backend = new FakeDndBackend();
        ClockDndController controller = new ClockDndController(backend);

        controller.update(false, true, true);
        controller.update(true, false, true);
        controller.update(true, true, false);
        backend.accessGranted = false;
        controller.update(true, true, true);

        assertFalse(controller.isActive());
        assertEquals(0, backend.activateCalls);

        backend.accessGranted = true;
        controller.update(true, true, true);

        assertTrue(controller.isActive());
        assertEquals(1, backend.activateCalls);
    }

    @Test
    public void repeatedRunningUpdatesDoNotReActivate() {
        FakeDndBackend backend = new FakeDndBackend();
        ClockDndController controller = new ClockDndController(backend);

        controller.update(true, true, true);
        controller.update(true, true, true);

        assertTrue(controller.isActive());
        assertEquals(1, backend.activateCalls);
        assertEquals(0, backend.deactivateCalls);
    }

    @Test
    public void deactivatesWhenClockStopsOrActivityStops() {
        FakeDndBackend backend = new FakeDndBackend();
        ClockDndController controller = new ClockDndController(backend);

        controller.update(true, true, true);
        assertTrue(controller.isActive());

        controller.update(true, false, true);
        assertFalse(controller.isActive());
        assertEquals(1, backend.deactivateCalls);

        controller.update(true, true, true);
        assertTrue(controller.isActive());
        assertEquals(1, backend.deactivateCalls);

        controller.update(true, true, false);
        assertFalse(controller.isActive());
        assertEquals(2, backend.deactivateCalls);

        controller.deactivate();
        assertEquals(2, backend.deactivateCalls);
    }

    @Test
    public void doesNotDeactivateWhenBackendRefusedActivation() {
        FakeDndBackend backend = new FakeDndBackend();
        backend.activateResult = false;
        ClockDndController controller = new ClockDndController(backend);

        controller.update(true, true, true);
        assertFalse(controller.isActive());

        controller.deactivate();
        assertEquals(0, backend.deactivateCalls);
    }

    @Test
    public void deactivateStaleRunsOnlyWhenAccessGranted() {
        FakeDndBackend backend = new FakeDndBackend();
        backend.accessGranted = false;
        ClockDndController controller = new ClockDndController(backend);

        controller.deactivateStale();
        assertEquals(0, backend.deactivateCalls);

        backend.accessGranted = true;
        controller.deactivateStale();
        assertEquals(1, backend.deactivateCalls);
    }

    @Test
    public void unsupportedPlatformNeverActivatesOrCleansUp() {
        FakeDndBackend backend = new FakeDndBackend();
        backend.supported = false;
        ClockDndController controller = new ClockDndController(backend);

        assertFalse(controller.isSupported());
        assertFalse(controller.isAccessGranted());

        controller.update(true, true, true);
        controller.deactivateStale();

        assertFalse(controller.isActive());
        assertEquals(0, backend.activateCalls);
        assertEquals(0, backend.deactivateCalls);
    }

    @Test
    public void retriesDeactivationAfterBackendFailure() {
        FakeDndBackend backend = new FakeDndBackend();
        ClockDndController controller = new ClockDndController(backend);

        controller.update(true, true, true);
        assertTrue(controller.isActive());

        backend.deactivateResult = false;
        controller.deactivate();
        assertFalse(controller.isActive());
        assertEquals(1, backend.deactivateCalls);

        backend.deactivateResult = true;
        controller.deactivate();
        assertFalse(controller.isActive());
        assertEquals(2, backend.deactivateCalls);

        controller.deactivate();
        assertEquals(2, backend.deactivateCalls);
    }

    @Test
    public void retriesStaleCleanupAfterStartupFailure() {
        FakeDndBackend backend = new FakeDndBackend();
        backend.deactivateResult = false;
        ClockDndController controller = new ClockDndController(backend);

        controller.deactivateStale();
        assertFalse(controller.isActive());
        assertEquals(1, backend.deactivateCalls);

        backend.deactivateResult = true;
        controller.update(true, false, true);
        assertEquals(2, backend.deactivateCalls);

        controller.deactivate();
        assertEquals(2, backend.deactivateCalls);
    }
}
