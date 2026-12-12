package com.moonshot.urlshortener.security;

/**
 * Who is asking, reduced to what access decisions need. The admin can reach
 * every link; anyone else only the links they created.
 */
public record Viewer(long userId, boolean admin) {

    public boolean canAccess(Long ownerId) {
        return admin || (ownerId != null && ownerId == userId);
    }
}
