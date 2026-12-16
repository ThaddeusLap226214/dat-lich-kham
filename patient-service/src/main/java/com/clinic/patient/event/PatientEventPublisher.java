package com.clinic.patient.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class PatientEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(PatientEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public PatientEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    // Chỉ phát khi giao dịch gộp / tách đã lưu xong, để giao dịch bị hủy thì Scheduling không chuyển lịch theo một lần gộp không tồn tại
    public void publish(PatientEvent event) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send(event);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                send(event);
            }
        });
    }

    private void send(PatientEvent event) {
        String routingKey = event.eventType() == PatientEvent.PatientEventType.PATIENT_MERGED
            ? Messaging.ROUTING_KEY_MERGED
            : Messaging.ROUTING_KEY_UNMERGED;
        try {
            rabbitTemplate.convertAndSend(Messaging.PATIENT_EXCHANGE, routingKey, event);
            log.info("Đã phát sự kiện {}: eventId={}, source={}, target={}",
                event.eventType(), event.eventId(), event.sourcePatientId(), event.targetPatientId());
        } catch (Exception e) {
            // DB đã lưu; không ném lỗi để lễ tân không nhận 500 cho thao tác đã thành công
            log.error("Không phát được sự kiện {} eventId={}: {}", event.eventType(), event.eventId(), e.getMessage());
        }
    }
}
