package com.cani.exception;

import com.cani.dto.wagereview.AbnormalWageWarningDto;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class AbnormalWageConfirmationException extends RuntimeException {
    private final HttpStatus status = HttpStatus.CONFLICT;
    private final String code = "ABNORMAL_WAGE_CONFIRMATION_REQUIRED";
    private final AbnormalWageWarningDto warningData;

    public AbnormalWageConfirmationException(String message, AbnormalWageWarningDto warningData) {
        super(message);
        this.warningData = warningData;
    }
}
