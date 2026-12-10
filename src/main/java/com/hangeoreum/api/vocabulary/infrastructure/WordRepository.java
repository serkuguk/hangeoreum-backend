package com.hangeoreum.api.vocabulary.infrastructure;

import com.hangeoreum.api.vocabulary.domain.Word;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

public interface WordRepository extends JpaRepository<Word, UUID> {

    /** pattern is always bound (use "%" for no search) — null text params break Postgres type inference */
    @Query("""
            select w from Word w
            where (lower(w.hangul) like :pattern or lower(w.translation) like :pattern)
              and (:topicId is null or w.topicId = :topicId)
              and (:missingAudio = false or w.audioUrl is null)
              and (:missingImage = false or w.imageUrl is null)
            order by w.createdAt desc
            """)
    Page<Word> search(@Param("pattern") String pattern, @Param("topicId") UUID topicId,
                      @Param("missingAudio") boolean missingAudio, @Param("missingImage") boolean missingImage,
                      Pageable pageable);

    @Query("select w.hangul from Word w where w.hangul in :hangul")
    Set<String> findExistingHangul(@Param("hangul") Collection<String> hangul);
}
