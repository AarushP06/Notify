package com.notify.support;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {

    /** NTF-43: the manager's list, most recent activity first. */
    @EntityGraph(attributePaths = "client")
    List<SupportTicket> findTop500ByStatusInOrderByLastActivityAtDescIdDesc(Collection<SupportTicketStatus> statuses);

    @EntityGraph(attributePaths = "client")
    @Query("select ticket from SupportTicket ticket where ticket.id = :id")
    Optional<SupportTicket> findDetails(@Param("id") Long id);

    /** Locked, so two managers replying or closing at once are applied one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ticket from SupportTicket ticket where ticket.id = :id")
    Optional<SupportTicket> findForUpdate(@Param("id") Long id);

    /** NTF-43: a client's own tickets. */
    List<SupportTicket> findByClient_IdOrderByLastActivityAtDescIdDesc(Long clientId);

    Optional<SupportTicket> findByIdAndClient_Id(Long id, Long clientId);
}
