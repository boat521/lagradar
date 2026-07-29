/*
 * Copyright 2026 the Lag Radar authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lagradar.platform;

import java.util.List;

/**
 * Everything a diagnostic report needs to describe the environment.
 *
 * @param brand              e.g. {@code Paper} or {@code Fabric}
 * @param installedExtensions plugin or mod names with versions
 */
public record PlatformInfo(
        String brand,
        String platformVersion,
        String minecraftVersion,
        String javaVersion,
        String osName,
        String osArch,
        int cpuCount,
        long uptimeMillis,
        List<String> jvmFlags,
        List<String> installedExtensions) {

    public PlatformInfo {
        jvmFlags = List.copyOf(jvmFlags);
        installedExtensions = List.copyOf(installedExtensions);
    }
}
