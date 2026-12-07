package com.cani.dto.chat;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CloseSupportChatRequestDto {

    @Size(max = 2000, message = "Phản hồi kết thúc không vượt quá 2000 ký tự")
    private String finalMessage;
}
