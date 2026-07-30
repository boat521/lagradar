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

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.EntityCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;

/**
 * Maps Minecraft types onto Lag Radar's cost categories.
 *
 * <p>Uses class hierarchy rather than an exhaustive type switch, so a mod's custom
 * villager still lands in the villager bucket instead of silently becoming
 * {@code OTHER} and disappearing from hotspot scoring. That matters more on Fabric than
 * on Paper, since heavily modded servers are the norm.
 */
final class FabricCategories {

    private FabricCategories() {
        throw new AssertionError("No instances.");
    }

    static EntityCategory of(Entity entity) {
        if (entity instanceof ItemEntity) {
            return EntityCategory.ITEM;
        }
        if (entity instanceof net.minecraft.world.entity.ExperienceOrb) {
            return EntityCategory.XP_ORB;
        }
        if (entity instanceof AbstractVillager) {
            return EntityCategory.VILLAGER;
        }
        if (entity instanceof AbstractMinecart) {
            return EntityCategory.MINECART;
        }
        if (entity instanceof Projectile) {
            return EntityCategory.PROJECTILE;
        }
        if (entity instanceof net.minecraft.world.entity.decoration.HangingEntity
                || entity instanceof net.minecraft.world.entity.decoration.ArmorStand
                || entity instanceof net.minecraft.world.entity.Display
                || entity instanceof net.minecraft.world.entity.Marker) {
            return EntityCategory.DISPLAY;
        }

        // Vanilla's own spawn grouping is the best available signal for anything else,
        // and it covers modded mobs that declare a category.
        if (entity instanceof Mob mob) {
            MobCategory category = mob.getType().getCategory();
            return switch (category) {
                case MONSTER -> EntityCategory.HOSTILE;
                case CREATURE, WATER_CREATURE, WATER_AMBIENT, AMBIENT, AXOLOTLS ->
                        EntityCategory.PASSIVE;
                default -> EntityCategory.HOSTILE;
            };
        }
        return EntityCategory.OTHER;
    }

    static BlockEntityCategory of(BlockEntity blockEntity) {
        if (blockEntity instanceof HopperBlockEntity) {
            return BlockEntityCategory.HOPPER;
        }
        if (blockEntity instanceof SpawnerBlockEntity
                || blockEntity instanceof net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity) {
            return BlockEntityCategory.SPAWNER;
        }
        if (blockEntity instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity
                || blockEntity instanceof net.minecraft.world.level.block.entity.CampfireBlockEntity) {
            return BlockEntityCategory.FURNACE_LIKE;
        }
        if (blockEntity instanceof BrewingStandBlockEntity) {
            return BlockEntityCategory.BREWING;
        }
        if (blockEntity instanceof net.minecraft.world.Container) {
            // Chests, barrels, shulkers, droppers. Effectively free unless open.
            return BlockEntityCategory.CHEST_LIKE;
        }
        return BlockEntityCategory.OTHER;
    }
}
