package com.swyp.vs.member.repository;

import com.swyp.vs.member.domain.Consent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentRepository extends JpaRepository<Consent, Long> {}
