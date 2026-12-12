package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.ImageAsset;
import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface ImageAssetRepository extends Repository<ImageAsset, Long> {
    Optional<ImageAsset> findFirstByObjectKeyOrderByIdAsc(String objectKey);
}
