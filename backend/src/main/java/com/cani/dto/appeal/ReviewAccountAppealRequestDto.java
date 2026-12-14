package com.cani.dto.appeal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReviewAccountAppealRequestDto {

    /**
     * APPROVED hoặc REJECTED
     */
    @NotBlank(message = "Quyết định phê duyệt không được để trống (APPROVED hoặc REJECTED)")
    private String decision;

    @Size(max = 2000, message = "Ghi chú của quản trị viên không được vượt quá 2000 ký tự")
    private String adminNotes;
}
