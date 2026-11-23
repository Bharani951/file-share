package com.example.fileshare.share;

import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Spring Data writes the implementation at startup, from the method names. */
public interface ShareRepository extends MongoRepository<Share, String> {

    Optional<Share> findByCode(String code); // → find one where code = ?
}