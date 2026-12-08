package com.kaiserdev.geminitrigger.drivers.engine;

import com.kaiserdev.geminitrigger.drivers.OemInterceptionDriver;

/**
 * Creates strictly ONE isolated OemExecutionEngine matching the active driver.
 * The other two OS-family engines are never instantiated in memory.
 */
public final class OemExecutionEngineFactory {

    private OemExecutionEngineFactory() {
    }

    public static OemExecutionEngine createForDriver(OemInterceptionDriver driver) {
        String id = driver != null ? driver.getDriverId() : OemInterceptionDriver.DRIVER_GENERIC;
        return createForDriverId(id);
    }

    public static OemExecutionEngine createForDriverId(String driverId) {
        if (OemInterceptionDriver.DRIVER_ORIGINOS_VIVO.equals(driverId)
                || OemInterceptionDriver.DRIVER_ORIGINOS_IQOO.equals(driverId)) {
            return new OriginOsExecutionEngine();
        }
        if (OemInterceptionDriver.DRIVER_COLOROS_OPLUS.equals(driverId)) {
            return new ColorOsExecutionEngine();
        }
        return new GenericExecutionEngine();
    }
}
