package com.notify.support;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SupportTicketReplyRepository extends JpaRepository<SupportTicketReply, Long> {

    List<SupportTicketReply> findByTicket_IdOrderByCreatedAtAscIdAsc(Long ticketId);
}
