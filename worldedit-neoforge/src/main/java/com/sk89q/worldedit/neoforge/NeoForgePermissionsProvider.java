/*
 * WorldEdit, a Minecraft world manipulation toolkit
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldEdit team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.sk89q.worldedit.neoforge;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public interface NeoForgePermissionsProvider {

    boolean hasPermission(ServerPlayer player, String permission);

    void registerPermission(String permission);

    class VanillaPermissionsProvider implements NeoForgePermissionsProvider {

        private final NeoForgePlatform platform;

        public VanillaPermissionsProvider(NeoForgePlatform platform) {
            this.platform = platform;
        }

        @Override
        public boolean hasPermission(ServerPlayer player, String permission) {
            NeoForgeConfiguration configuration = platform.getConfiguration();
            return configuration.cheatMode
                || ServerLifecycleHooks.getCurrentServer().getPlayerList().isOp(player.getGameProfile())
                || (configuration.creativeEnable && player.gameMode.getGameModeForPlayer() == GameType.CREATIVE);
        }

        @Override
        public void registerPermission(String permission) {
        }
    }

    /**
     * Exposes WorldEdit's permissions as NeoForge {@link PermissionNode}s, so that any permission
     * mod hooking into NeoForge's {@link PermissionAPI} (e.g. LuckPerms) can grant them individually.
     *
     * <p>Falls back to {@code fallback} (vanilla OP / cheat-mode / creative-mode) whenever no such
     * mod is installed, since that's what {@link net.neoforged.neoforge.server.permission.handler.DefaultPermissionHandler}
     * uses each node's default resolver for.</p>
     */
    final class NativePermissionApiProvider implements NeoForgePermissionsProvider {

        private final NeoForgePermissionsProvider fallback;
        private final Map<String, PermissionNode<Boolean>> nodes = new ConcurrentHashMap<>();

        public NativePermissionApiProvider(NeoForgePermissionsProvider fallback) {
            this.fallback = fallback;
            NeoForge.EVENT_BUS.register(this);
        }

        @SubscribeEvent
        public void onGatherPermissionNodes(PermissionGatherEvent.Nodes event) {
            event.addNodes(new ArrayList<PermissionNode<?>>(nodes.values()));
        }

        @Override
        public void registerPermission(String permission) {
            nodes.computeIfAbsent(permission, perm -> {
                int dot = perm.indexOf('.');
                String modId = dot >= 0 ? perm.substring(0, dot) : "worldedit";
                String nodeName = dot >= 0 ? perm.substring(dot + 1) : perm;
                return new PermissionNode<>(modId, nodeName, PermissionTypes.BOOLEAN,
                    (player, uuid, context) -> player != null && fallback.hasPermission(player, perm));
            });
        }

        @Override
        public boolean hasPermission(ServerPlayer player, String permission) {
            PermissionNode<Boolean> node = nodes.get(permission);
            if (node == null) {
                return fallback.hasPermission(player, permission);
            }
            return PermissionAPI.getPermission(player, node);
        }
    }
}
