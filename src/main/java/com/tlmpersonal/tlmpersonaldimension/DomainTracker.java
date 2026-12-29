package com.tlmpersonal.tlmpersonaldimension;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Remembers the server-side Domain / Cherry Domain entities, so "which domains are near this box?"
 * does not need a world entity search. These questions are asked for nearly every entity every tick,
 * and there are usually no domains at all.
 *
 * <p>{@link #find} returns the same result as {@code level.getEntitiesOfClass(type, box)}.
 */
public final class DomainTracker {
    private static final List<Entity> DOMAINS = new CopyOnWriteArrayList<>();

    private DomainTracker() {
    }

    /**
     * Call from the entity's onAddedToLevel(). Entries are only dropped once the entity is removed:
     * onRemovedFromLevel() also fires when a chunk is merely hidden, and nothing re-adds it afterwards.
     */
    public static void track(Entity domain) {
        if (domain.level().isClientSide)
            return;
        DOMAINS.removeIf(Entity::isRemoved);
        for (Entity known : DOMAINS) {
            if (known == domain)
                return;
        }
        DOMAINS.add(domain);
    }

    public static void clear() {
        DOMAINS.clear();
    }

    public static <T extends Entity> List<T> find(ServerLevel level, Class<T> type, AABB box) {
        T only = null;
        for (Entity entity : DOMAINS) {
            if (entity.level() != level || entity.isRemoved() || !type.isInstance(entity)
                    || !entity.getBoundingBox().intersects(box)
                    || level.getEntity(entity.getId()) != entity) // hidden chunks are invisible to searches
                continue;
            if (only != null) // overlapping domains: use the vanilla search to keep its ordering
                return level.getEntitiesOfClass(type, box);
            only = type.cast(entity);
        }
        return only == null ? List.of() : List.of(only);
    }
}
