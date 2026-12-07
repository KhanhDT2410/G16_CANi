package com.cani.service;

import com.cani.dto.dispute.DisputeDetailResponseDto.ShiftProofDto;
import com.cani.entity.*;
import com.cani.entity.enums.UserRole;
import com.cani.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

/**
 * Thu thập toàn bộ hình ảnh/tài liệu minh chứng phát sinh trong ca làm việc
 * (Điểm danh QR, Checklist đầu việc, Chứng từ thanh toán, Chat ca làm & Chat 1-1)
 * phục vụ Admin / CSKH đối chiếu khi giải quyết tranh chấp.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DisputeShiftProofCollector {

    private final AttendanceLogRepository attendanceLogRepository;
    private final PaymentRepository paymentRepository;
    private final ChatConversationRepository chatConversationRepository;
    private final ChatParticipantRepository chatParticipantRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public List<ShiftProofDto> collect(Dispute dispute, ShiftAssignment assignment, Map<UUID, User> usersById) {
        if (dispute == null) {
            return List.of();
        }
        List<ShiftProofDto> proofs = new ArrayList<>();
        PartyMeta meta = resolvePartyMeta(dispute, assignment, usersById);

        if (assignment != null && assignment.getAssignmentId() != null) {
            collectAttendanceProof(assignment, meta, proofs);
            collectChecklistProofs(assignment, meta, proofs);
            collectPaymentProof(assignment.getAssignmentId(), meta, proofs);
            if (assignment.getShift() != null && assignment.getShift().getShiftId() != null) {
                collectShiftChatProofs(assignment.getShift().getShiftId(), meta, proofs);
            }
        }
        if (dispute.getComplainantId() != null && dispute.getRespondentId() != null) {
            collectDirectChatProofs(dispute.getComplainantId(), dispute.getRespondentId(), meta, proofs);
        }

        proofs.sort(Comparator.comparing(
                ShiftProofDto::getSubmittedAt,
                Comparator.nullsLast(Comparator.naturalOrder())
        ));
        return proofs;
    }

    /**
     * Giải nén danh sách URL ảnh nếu chuỗi evidence bị lưu dưới dạng JSON ({"proofUrls":[...]} hoặc mảng).
     */
    public List<String> extractEvidenceUrls(String rawEvidence) {
        if (rawEvidence == null || rawEvidence.isBlank()) {
            return List.of();
        }
        String trimmed = rawEvidence.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return List.of(trimmed);
        }
        try {
            JsonNode node = objectMapper.readTree(trimmed);
            List<String> urls = new ArrayList<>();
            if (node.isArray()) {
                node.forEach(item -> {
                    if (item.isTextual() && !item.asText().isBlank()) {
                        urls.add(item.asText().trim());
                    }
                });
            } else if (node.isObject() && node.has("proofUrls") && node.get("proofUrls").isArray()) {
                node.get("proofUrls").forEach(item -> {
                    if (item.isTextual() && !item.asText().isBlank()) {
                        urls.add(item.asText().trim());
                    }
                });
            }
            return urls.isEmpty() && !trimmed.startsWith("{") ? List.of(trimmed) : urls;
        } catch (Exception e) {
            return List.of(trimmed);
        }
    }

    private void collectAttendanceProof(ShiftAssignment assignment, PartyMeta meta, List<ShiftProofDto> proofs) {
        attendanceLogRepository.findByShiftAssignment_AssignmentId(assignment.getAssignmentId()).ifPresent(al -> {
            if (al.getProofImageUrl() != null && !al.getProofImageUrl().isBlank()) {
                proofs.add(ShiftProofDto.builder()
                        .id("att-" + al.getAttendanceId())
                        .source("ATTENDANCE")
                        .sourceLabel("Điểm danh vào ca")
                        .submittedById(meta.workerUserId)
                        .submittedByName(meta.workerName)
                        .submittedByRole("WORKER")
                        .fileUrl(al.getProofImageUrl().trim())
                        .title("Ảnh xác thực điểm danh QR")
                        .submittedAt(al.getProofSubmittedAt() != null ? al.getProofSubmittedAt() : al.getCheckinTime())
                        .build());
            }
        });
    }

    private void collectChecklistProofs(ShiftAssignment assignment, PartyMeta meta, List<ShiftProofDto> proofs) {
        if (assignment.getChecklistProgress() == null || assignment.getChecklistProgress().isBlank()) {
            return;
        }
        Map<String, String> taskTitles = parseChecklistTitles(assignment.getShift());
        try {
            JsonNode root = objectMapper.readTree(assignment.getChecklistProgress());
            if (root.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> entry = fields.next();
                    addChecklistNodeProof(entry.getKey(), entry.getValue(), taskTitles, meta, proofs);
                }
            } else if (root.isArray()) {
                for (JsonNode item : root) {
                    String id = item.has("id") ? item.get("id").asText("") : "";
                    addChecklistNodeProof(id, item, taskTitles, meta, proofs);
                }
            }
        } catch (Exception e) {
            log.warn(
                    "Không thể đọc checklistProgress của assignment {}: {}",
                    assignment.getAssignmentId(),
                    e.getMessage()
            );
        }
    }

    private void addChecklistNodeProof(
            String itemId,
            JsonNode node,
            Map<String, String> taskTitles,
            PartyMeta meta,
            List<ShiftProofDto> proofs
    ) {
        if (node == null || !node.isObject()) {
            return;
        }
        String url = textOrNull(node, "evidenceImageUrl");
        if (url == null) {
            url = textOrNull(node, "proofUrl");
        }
        if (url == null) {
            return;
        }

        Instant submittedAt = parseInstantOrNull(textOrNull(node, "evidenceSubmittedAt"));
        if (submittedAt == null) submittedAt = parseInstantOrNull(textOrNull(node, "completedAt"));
        String title = taskTitles.getOrDefault(itemId, "Đầu việc trong ca");

        proofs.add(ShiftProofDto.builder()
                .id("chk-" + itemId + "-" + Math.abs(url.hashCode()))
                .source("CHECKLIST")
                .sourceLabel("Minh chứng đầu việc")
                .submittedById(meta.workerUserId)
                .submittedByName(meta.workerName)
                .submittedByRole("WORKER")
                .fileUrl(url)
                .title(title)
                .submittedAt(submittedAt)
                .build());
    }

    private void collectPaymentProof(UUID assignmentId, PartyMeta meta, List<ShiftProofDto> proofs) {
        paymentRepository.findByAssignmentId(assignmentId).ifPresent(p -> {
            if (p.getPaymentProofUrl() != null && !p.getPaymentProofUrl().isBlank()) {
                String note = p.getDeclaredAmount() != null
                        ? String.format("Số tiền khai báo: %,.0f đ%s", p.getDeclaredAmount(),
                        p.getPaymentMethod() != null ? " (" + p.getPaymentMethod() + ")" : "")
                        : null;
                proofs.add(ShiftProofDto.builder()
                        .id("pay-" + p.getPaymentId())
                        .source("PAYMENT")
                        .sourceLabel("Chứng từ thanh toán")
                        .submittedById(meta.eoUserId)
                        .submittedByName(meta.eoName)
                        .submittedByRole("EVENT_ORGANIZER")
                        .fileUrl(p.getPaymentProofUrl().trim())
                        .title("Biên lai / Chứng từ trả thù lao")
                        .note(note)
                        .submittedAt(p.getDeclaredAt() != null ? p.getDeclaredAt() : p.getUpdatedAt())
                        .build());
            }
        });
    }

    private void collectShiftChatProofs(UUID shiftId, PartyMeta meta, List<ShiftProofDto> proofs) {
        chatConversationRepository.findByTypeAndShiftId("SHIFT", shiftId).ifPresent(conv -> {
            List<ChatMessage> msgs = chatMessageRepository.findByConversationIdOrderByCreatedAtAsc(conv.getId());
            for (ChatMessage m : msgs) {
                if (m.getAttachmentUrl() == null || m.getAttachmentUrl().isBlank()) continue;
                if (meta.isKnownParty(m.getSenderId())) {
                    addChatMessageProof("shift-chat-", "Chat trong ca", m, meta, proofs);
                }
            }
        });
    }

    private void collectDirectChatProofs(UUID user1, UUID user2, PartyMeta meta, List<ShiftProofDto> proofs) {
        List<UUID> convIds = chatParticipantRepository.findDirectConversationIds(user1, user2);
        for (UUID convId : convIds) {
            List<ChatMessage> msgs = chatMessageRepository.findByConversationIdOrderByCreatedAtAsc(convId);
            for (ChatMessage m : msgs) {
                if (m.getAttachmentUrl() != null && !m.getAttachmentUrl().isBlank()) {
                    addChatMessageProof("direct-chat-", "Chat trực tiếp 2 bên", m, meta, proofs);
                }
            }
        }
    }

    private void addChatMessageProof(
            String idPrefix, String sourceLabel, ChatMessage m, PartyMeta meta, List<ShiftProofDto> proofs) {
        String role = Objects.equals(m.getSenderId(), meta.eoUserId) ? "EVENT_ORGANIZER" : "WORKER";
        String name = Objects.equals(m.getSenderId(), meta.eoUserId) ? meta.eoName : meta.workerName;
        if (name == null && m.getSenderId() != null) {
            User u = userRepository.findById(m.getSenderId()).orElse(null);
            if (u != null) {
                name = u.getFullName();
                role = u.getRole() != null ? u.getRole().name() : role;
            }
        }
        String source = "SHIFT_CHAT";
        if ("direct-chat-".equals(idPrefix)) source = "DIRECT_CHAT";

        proofs.add(ShiftProofDto.builder()
                .id(idPrefix + m.getId())
                .source(source)
                .sourceLabel(sourceLabel)
                .submittedById(m.getSenderId())
                .submittedByName(name != null ? name : "Thành viên ca")
                .submittedByRole(role)
                .fileUrl(m.getAttachmentUrl().trim())
                .title(sourceLabel)
                .note(m.getMessageText() != null && !m.getMessageText().isBlank() ? m.getMessageText() : null)
                .submittedAt(m.getCreatedAt())
                .build());
    }

    private Map<String, String> parseChecklistTitles(Shift shift) {
        Map<String, String> map = new HashMap<>();
        if (shift == null || shift.getChecklist() == null || shift.getChecklist().isBlank()) return map;
        try {
            JsonNode arr = objectMapper.readTree(shift.getChecklist());
            if (arr.isArray()) {
                int idx = 1;
                for (JsonNode item : arr) {
                    if (item.isObject()) {
                        String id = item.has("id") ? item.get("id").asText("chk_" + idx) : "chk_" + idx;
                        String title = item.has("title") ? item.get("title").asText("Nhiệm vụ " + idx)
                                : (item.has("name") ? item.get("name").asText("Nhiệm vụ " + idx) : "Nhiệm vụ " + idx);
                        map.put(id, title);
                    } else if (item.isTextual()) {
                        map.put("chk_" + idx, item.asText());
                    }
                    idx++;
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private PartyMeta resolvePartyMeta(Dispute dispute, ShiftAssignment sa, Map<UUID, User> usersById) {
        UUID workerUserId = null;
        String workerName = null;
        UUID eoUserId = null;
        String eoName = null;

        if (sa != null) {
            if (sa.getWorker() != null && sa.getWorker().getUser() != null) {
                workerUserId = sa.getWorker().getUser().getUserId();
                workerName = sa.getWorker().getUser().getFullName();
            }
            if (sa.getShift() != null && sa.getShift().getEvent() != null
                    && sa.getShift().getEvent().getEventOrganizer() != null) {
                EventOrganizer eo = sa.getShift().getEvent().getEventOrganizer();
                if (eo.getUser() != null) eoUserId = eo.getUser().getUserId();
                eoName = eo.getCompanyName() != null ? eo.getCompanyName()
                        : (eo.getUser() != null ? eo.getUser().getFullName() : null);
            }
        }
        for (UUID uid : Arrays.asList(dispute.getComplainantId(), dispute.getRespondentId())) {
            if (uid == null) continue;
            User u = usersById != null ? usersById.get(uid) : userRepository.findById(uid).orElse(null);
            if (u == null) continue;
            if (u.getRole() == UserRole.WORKER && workerUserId == null) {
                workerUserId = u.getUserId();
                workerName = u.getFullName();
            } else if (u.getRole() == UserRole.EVENT_ORGANIZER && eoUserId == null) {
                eoUserId = u.getUserId();
                eoName = u.getFullName();
            }
        }
        return new PartyMeta(workerUserId, workerName, eoUserId, eoName);
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return null;
        String val = node.get(field).asText("").trim();
        return val.isEmpty() ? null : val;
    }

    private Instant parseInstantOrNull(String val) {
        if (val == null || val.isBlank()) return null;
        try {
            return Instant.parse(val);
        } catch (Exception e) {
            return null;
        }
    }

    private record PartyMeta(UUID workerUserId, String workerName, UUID eoUserId, String eoName) {
        boolean isKnownParty(UUID senderId) {
            if (senderId == null) return false;
            if (workerUserId == null && eoUserId == null) return true;
            return Objects.equals(senderId, workerUserId) || Objects.equals(senderId, eoUserId);
        }
    }
}
