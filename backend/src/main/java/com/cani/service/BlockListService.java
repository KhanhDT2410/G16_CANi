package com.cani.service;

import com.cani.dto.block.BlockUserRequestDto;
import com.cani.dto.block.BlockedUserResponseDto;
import com.cani.entity.BlockList;
import com.cani.entity.DispatchProposal;
import com.cani.entity.User;
import com.cani.entity.enums.ProposalStatus;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.BlockListRepository;
import com.cani.repository.DispatchProposalRepository;
import com.cani.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BlockListService {

    private final BlockListRepository blockListRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private DispatchProposalRepository dispatchProposalRepository;

    /**
     * UC-39: Xem danh sách chặn của người dùng hiện tại
     */
    @Transactional(readOnly = true)
    public List<BlockedUserResponseDto> getBlockedList(UUID blockerId) {
        log.info("Lấy danh sách chặn cho blockerId: {}", blockerId);
        List<BlockList> blockLists = blockListRepository.findByBlockerIdWithDetails(blockerId);
        return blockLists.stream()
                .map(this::mapToResponseDto)
                .collect(Collectors.toList());
    }

    /**
     * UC-38: Thêm một người dùng (Event Organizer / Worker) vào danh sách chặn
     */
    @Transactional
    public BlockedUserResponseDto blockUser(UUID blockerId, BlockUserRequestDto request) {
        UUID blockedId = request.getBlockedUserId();
        log.info("Thực hiện chặn: blockerId={} -> blockedId={}", blockerId, blockedId);

        if (blockerId.equals(blockedId)) {
            throw new BadRequestException("Bạn không thể tự chặn chính mình");
        }

        if (blockListRepository.existsByBlocker_UserIdAndBlocked_UserId(blockerId, blockedId)) {
            throw new BadRequestException("Người dùng này đã có trong danh sách chặn của bạn");
        }

        User blocker = userRepository.findById(blockerId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", blockerId));
        User blocked = userRepository.findById(blockedId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", blockedId));

        BlockList blockList = BlockList.builder()
                .blocker(blocker)
                .blocked(blocked)
                .reason(request.getReason() != null ? request.getReason().trim() : null)
                .build();

        BlockList saved = blockListRepository.save(blockList);
        expirePendingProposalsBetween(blockerId, blockedId);
        log.info("Đã chặn thành công: blockId={}", saved.getBlockId());
        return mapToResponseDto(saved);
    }

    private void expirePendingProposalsBetween(UUID userAId, UUID userBId) {
        if (dispatchProposalRepository == null || userAId == null || userBId == null) {
            return;
        }
        List<DispatchProposal> pending = dispatchProposalRepository.findByStatus(ProposalStatus.PENDING);
        if (pending == null || pending.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        List<DispatchProposal> toExpire = new ArrayList<>();
        for (DispatchProposal proposal : pending) {
            if (isProposalBetweenUsers(proposal, userAId, userBId)) {
                proposal.setStatus(ProposalStatus.EXPIRED);
                proposal.setRespondedAt(now);
                toExpire.add(proposal);
            }
        }
        if (!toExpire.isEmpty()) {
            dispatchProposalRepository.saveAll(toExpire);
            log.info("Đã tự động hết hạn {} đề xuất PENDING giữa {} và {} sau khi chặn",
                    toExpire.size(), userAId, userBId);
        }
    }

    private boolean isProposalBetweenUsers(DispatchProposal proposal, UUID userAId, UUID userBId) {
        if (proposal == null) {
            return false;
        }
        UUID workerUserId = (proposal.getWorker() != null && proposal.getWorker().getUser() != null)
                ? proposal.getWorker().getUser().getUserId()
                : null;
        UUID eoUserId = (proposal.getShift() != null
                && proposal.getShift().getEvent() != null
                && proposal.getShift().getEvent().getEventOrganizer() != null
                && proposal.getShift().getEvent().getEventOrganizer().getUser() != null)
                ? proposal.getShift().getEvent().getEventOrganizer().getUser().getUserId()
                : null;
        if (workerUserId == null || eoUserId == null) {
            return false;
        }
        return (userAId.equals(workerUserId) && userBId.equals(eoUserId))
                || (userBId.equals(workerUserId) && userAId.equals(eoUserId));
    }

    /**
     * UC-39: Bỏ chặn một người dùng
     */
    @Transactional
    public void unblockUser(UUID blockerId, UUID blockedId) {
        log.info("Thực hiện bỏ chặn: blockerId={} -> blockedId={}", blockerId, blockedId);

        BlockList blockList = blockListRepository
                .findByBlocker_UserIdAndBlocked_UserId(blockerId, blockedId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy người dùng này trong danh sách chặn của bạn"
                ));

        blockListRepository.delete(blockList);
        log.info("Đã bỏ chặn thành công cho blockedId: {}", blockedId);
    }

    /**
     * Kiểm tra hai người dùng có ai chặn người kia hay không (phục vụ Dispatch & Matching)
     */
    @Transactional(readOnly = true)
    public boolean isEitherBlocked(UUID userAId, UUID userBId) {
        return blockListRepository.existsByBlocker_UserIdAndBlocked_UserId(userAId, userBId)
                || blockListRepository.existsByBlocker_UserIdAndBlocked_UserId(userBId, userAId);
    }

    /**
     * Lấy tập userId bị chặn hai chiều của một người dùng trong 1 câu truy vấn (tránh N+1 khi lọc nhiều ca)
     */
    @Transactional(readOnly = true)
    public Set<UUID> getMutuallyBlockedUserIds(UUID userId) {
        if (userId == null) {
            return Collections.emptySet();
        }
        Set<UUID> ids = blockListRepository.findMutuallyBlockedUserIds(userId);
        return ids != null ? ids : Collections.emptySet();
    }

    private BlockedUserResponseDto mapToResponseDto(BlockList blockList) {
        User blocked = blockList.getBlocked();
        return BlockedUserResponseDto.builder()
                .blockId(blockList.getBlockId())
                .blockedUserId(blocked.getUserId())
                .fullName(blocked.getFullName())
                .email(blocked.getEmail())
                .phone(blocked.getPhone())
                .role(blocked.getRole())
                .avatarUrl(blocked.getAvatarUrl())
                .reason(blockList.getReason())
                .blockedAt(blockList.getCreatedAt())
                .build();
    }
}
