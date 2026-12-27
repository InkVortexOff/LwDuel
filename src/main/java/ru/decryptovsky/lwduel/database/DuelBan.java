package ru.decryptovsky.lwduel.database;

import java.util.UUID;

public record DuelBan(UUID uuid, String name, long expiresAt) {

    public boolean expired(long now) {
        return expiresAt != Long.MAX_VALUE && expiresAt <= now;
    }

    public boolean permanent() {
        return expiresAt == Long.MAX_VALUE;
    }
}
