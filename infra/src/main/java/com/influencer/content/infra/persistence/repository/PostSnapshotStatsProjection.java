package com.influencer.content.infra.persistence.repository;

import java.util.UUID;

/** Projection: tổng hợp snapshot theo từng post trong một campaign. */
public interface PostSnapshotStatsProjection {

    UUID getPostId();

    long getSnapshotCount();

    String getLatestAnomaly();
}
