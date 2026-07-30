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
package com.lagradar.paper;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.EntityCategory;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;

/**
 * Maps Bukkit types onto Lag Radar's cost categories.
 *
 * <p>Written as switches over {@link EntityType} and {@link Material} rather than
 * {@code instanceof} chains, because this runs once per entity per census on the
 * server thread and a switch over an enum compiles to a jump table.
 */
final class PaperCategories {

    private PaperCategories() {
        throw new AssertionError("No instances.");
    }

    static EntityCategory of(Entity entity) {
        return switch (entity.getType()) {
            case ITEM -> EntityCategory.ITEM;
            case EXPERIENCE_ORB -> EntityCategory.XP_ORB;
            case VILLAGER, WANDERING_TRADER -> EntityCategory.VILLAGER;
            case MINECART, CHEST_MINECART, FURNACE_MINECART, TNT_MINECART,
                    HOPPER_MINECART, SPAWNER_MINECART, COMMAND_BLOCK_MINECART ->
                    EntityCategory.MINECART;
            case ARROW, SPECTRAL_ARROW, TRIDENT, SNOWBALL, EGG, ENDER_PEARL,
                    FIREBALL, SMALL_FIREBALL, DRAGON_FIREBALL, WITHER_SKULL,
                    SHULKER_BULLET, LLAMA_SPIT, FIREWORK_ROCKET ->
                    EntityCategory.PROJECTILE;
            case ITEM_FRAME, GLOW_ITEM_FRAME, ARMOR_STAND, PAINTING,
                    ITEM_DISPLAY, BLOCK_DISPLAY, TEXT_DISPLAY, INTERACTION, MARKER ->
                    EntityCategory.DISPLAY;
            default -> fromCategory(entity);
        };
    }

    /**
     * Falls back to living-entity classification.
     *
     * <p>Uses {@code Monster}/{@code Animals} rather than an exhaustive type switch so
     * that modded or newly added mobs still land in a sensible bucket instead of
     * silently becoming {@code OTHER} and disappearing from hotspot scoring.
     */
    private static EntityCategory fromCategory(Entity entity) {
        if (entity instanceof org.bukkit.entity.Monster) {
            return EntityCategory.HOSTILE;
        }
        if (entity instanceof org.bukkit.entity.Animals
                || entity instanceof org.bukkit.entity.WaterMob
                || entity instanceof org.bukkit.entity.Ambient) {
            return EntityCategory.PASSIVE;
        }
        if (entity instanceof org.bukkit.entity.Projectile) {
            return EntityCategory.PROJECTILE;
        }
        if (entity instanceof org.bukkit.entity.Mob) {
            // Anything else that ticks AI is closer to hostile in cost than to a sign.
            return EntityCategory.HOSTILE;
        }
        return EntityCategory.OTHER;
    }

    static BlockEntityCategory of(Material material) {
        return switch (material) {
            case HOPPER -> BlockEntityCategory.HOPPER;
            case SPAWNER, TRIAL_SPAWNER, CREAKING_HEART -> BlockEntityCategory.SPAWNER;
            case FURNACE, BLAST_FURNACE, SMOKER, CAMPFIRE, SOUL_CAMPFIRE ->
                    BlockEntityCategory.FURNACE_LIKE;
            case BREWING_STAND -> BlockEntityCategory.BREWING;
            case CHEST, TRAPPED_CHEST, BARREL, ENDER_CHEST, DISPENSER, DROPPER,
                    SHULKER_BOX, WHITE_SHULKER_BOX, ORANGE_SHULKER_BOX, MAGENTA_SHULKER_BOX,
                    LIGHT_BLUE_SHULKER_BOX, YELLOW_SHULKER_BOX, LIME_SHULKER_BOX,
                    PINK_SHULKER_BOX, GRAY_SHULKER_BOX, LIGHT_GRAY_SHULKER_BOX,
                    CYAN_SHULKER_BOX, PURPLE_SHULKER_BOX, BLUE_SHULKER_BOX,
                    BROWN_SHULKER_BOX, GREEN_SHULKER_BOX, RED_SHULKER_BOX,
                    BLACK_SHULKER_BOX -> BlockEntityCategory.CHEST_LIKE;
            default -> BlockEntityCategory.OTHER;
        };
    }
}
