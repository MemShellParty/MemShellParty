package com.reajason.javaweb.memshell.spi;

import com.reajason.javaweb.memshell.MemShellResult;

/**
 * SPI extension point that modifies a generated {@link MemShellResult} in place.
 * <p>
 * Enabled extensions are executed after the memshell result is fully assembled
 * (including obfuscation and probe wrapping) and before the result is returned or packed.
 * Implementations should keep derived size/Base64 fields consistent by relying on
 * {@link MemShellResult#refreshDerivedFields()} which the registry calls after each extension.
 */
public interface MemShellResultExtension {
    void modify(MemShellResult result);
}
