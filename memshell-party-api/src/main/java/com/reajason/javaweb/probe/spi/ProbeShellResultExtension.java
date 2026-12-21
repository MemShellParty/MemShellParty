package com.reajason.javaweb.probe.spi;

import com.reajason.javaweb.probe.ProbeShellResult;

/**
 * SPI extension point that modifies a generated {@link ProbeShellResult} in place.
 * <p>
 * Enabled extensions are executed after the probe shell result is fully assembled
 * (including obfuscation) and before the result is returned or packed.
 */
public interface ProbeShellResultExtension {
    void modify(ProbeShellResult result);
}
