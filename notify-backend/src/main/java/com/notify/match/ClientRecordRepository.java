package com.notify.match;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClientRecordRepository extends JpaRepository<ClientRecord, UUID> { }
