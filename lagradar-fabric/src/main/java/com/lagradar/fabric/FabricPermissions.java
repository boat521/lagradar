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
package com.lagradar.fabric;

import com.lagradar.command.Permissions;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.commands.CommandSourceStack;

/**
 * Permission checks on Fabric, which has no permission system of its own.
 *
 * <p>Uses {@code fabric-permissions-api} when a permissions mod such as LuckPerms has
 * provided it, so the same four node names configure Lag Radar on Fabric as on Paper.
 *
 * <p>It is resolved <b>reflectively</b> rather than declared as a build dependency, so a
 * server with no permissions mod carries no unresolved class references and the build does
 * not depend on an optional third-party maven being reachable.
 *
 * <p>Without it, this falls back to vanilla permissions. Note that Minecraft 26 replaced
 * integer operator levels with a {@code PermissionSet}, so the old
 * {@code hasPermissionLevel(2)} no longer exists; the equivalent checks are
 * {@code COMMANDS_GAMEMASTER} (was level 2) and {@code COMMANDS_ADMIN} (was level 3).
 */
final class FabricPermissions {

    private static final String API_CLASS = "me.lucko.fabric.api.permissions.v0.Permissions";

    private final MethodHandle checkHandle;
    private final boolean apiPresent;

    private FabricPermissions(MethodHandle checkHandle, boolean apiPresent) {
        this.checkHandle = checkHandle;
        this.apiPresent = apiPresent;
    }

    /**
     * Resolves the optional API once, at startup.
     *
     * <p>A failed lookup is cached as a null handle. Repeating a failing {@code
     * Class.forName} on every permission check would be a small, permanent, silly cost.
     */
    static FabricPermissions resolve() {
        try {
            Class<?> api = Class.forName(API_CLASS);
            // Takes the command source stack itself; CommandSourceStack.source is private.
            MethodHandle handle = MethodHandles.publicLookup().findStatic(api, "check",
                    MethodType.methodType(boolean.class,
                            net.minecraft.commands.SharedSuggestionProvider.class,
                            String.class, boolean.class));
            return new FabricPermissions(handle, true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return new FabricPermissions(null, false);
        }
    }

    boolean apiPresent() {
        return apiPresent;
    }

    boolean check(CommandSourceStack source, String node) {
        if (checkHandle != null) {
            try {
                return (boolean) checkHandle.invoke(source, node, vanillaFallback(source, node));
            } catch (Throwable e) {
                // A misbehaving optional API must not break a command outright.
                return vanillaFallback(source, node);
            }
        }
        return vanillaFallback(source, node);
    }

    /** Vanilla equivalent of the old operator levels. */
    private static boolean vanillaFallback(CommandSourceStack source, String node) {
        return source.permissions().hasPermission(
                Permissions.ELEVATED.contains(node)
                        ? net.minecraft.server.permissions.Permissions.COMMANDS_ADMIN
                        : net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }

    String describe() {
        return apiPresent
                ? "using fabric-permissions-api, so LuckPerms and similar will work"
                : "no permissions mod found, using vanilla operator permissions";
    }
}
