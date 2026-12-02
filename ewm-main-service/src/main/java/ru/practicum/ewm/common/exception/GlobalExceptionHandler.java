package ru.practicum.ewm.common.exception;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import ru.practicum.ewm.common.dto.ErrorResponse;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleEntityNotFoundExceptionErrors(EntityNotFoundException ex) {
        log.warn("Объект не найден: {}", ex.getMessage());
        log.debug("Объект не найден", ex);
        return createErrorResponse(HttpStatus.NOT_FOUND, "Объект не найден", ex.getMessage());
    }

    @ExceptionHandler(EntityAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleEntityAlreadyExistsErrors(EntityAlreadyExistsException ex) {
        log.warn("Нарушение уникальности: {}", ex.getMessage());
        log.debug("Нарушение уникальности", ex);
        return createErrorResponse(HttpStatus.CONFLICT, "Нарушение уникальности", ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("Нарушение целостности: {}", ex.getMessage());
        log.debug("Нарушение целостности", ex);
        return createErrorResponse(HttpStatus.CONFLICT,
                "Нарушение целостности",
                "Нарушено ограничение целостности данных");
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handlePessimisticLockingFailure(PessimisticLockingFailureException ex) {
        log.warn("Конфликт блокировки: {}", ex.getMessage());
        log.debug("Конфликт блокировки", ex);
        return createErrorResponse(HttpStatus.CONFLICT,
                "Конфликт при обновлении данных",
                "Ресурс временно заблокирован другой транзакцией. Повторите запрос позже.");
    }

    @ExceptionHandler(EntityUpdateForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleEntityUpdateForbiddenErrors(EntityUpdateForbiddenException ex) {
        log.warn("Изменение события невозможно: {}", ex.getMessage());
        log.debug("Изменение события невозможно", ex);
        return createErrorResponse(HttpStatus.CONFLICT, "Изменение события невозможно", ex.getMessage());
    }

    @ExceptionHandler(IllegalRequestParamException.class)
    public ResponseEntity<ErrorResponse> handleIllegalRequestParamException(IllegalRequestParamException ex) {
        log.warn("Неверный параметр запроса: {}", ex.getMessage());
        log.debug("Неверный параметр запроса", ex);
        return createErrorResponse(HttpStatus.BAD_REQUEST, "Неверный параметр запроса", ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        List<String> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> "Field: %s. Error: %s. Value: %s".formatted(
                        error.getField(), error.getDefaultMessage(), error.getRejectedValue()))
                .toList();
        String message = errors.isEmpty()
                ? "Ошибка валидации параметров запроса"
                : errors.getFirst();

        log.warn("Ошибка валидации: {}", errors);
        log.debug("Ошибка валидации", ex);

        return createErrorResponse(HttpStatus.BAD_REQUEST,
                "Ошибка валидации",
                message,
                errors);
    }

    @ExceptionHandler({ConstraintViolationException.class, IllegalArgumentException.class})
    public ResponseEntity<ErrorResponse> handleConstraintViolation(Exception ex) {

        log.warn("Нарушение ограничений параметров: {}", ex.getMessage());
        log.debug("Нарушение ограничений параметров", ex);

        return createErrorResponse(HttpStatus.BAD_REQUEST,
                "Нарушение ограничений параметров",
                ex.getMessage());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ErrorResponse> handleIncorrectRequestErrors(Exception ex) {

        log.warn("Ошибка парсинга запроса: {}", ex.getMessage());
        log.debug("Ошибка парсинга запроса", ex);

        return createErrorResponse(HttpStatus.BAD_REQUEST,
                "Ошибка парсинга запроса",
                ex.getMessage());
    }

    @ExceptionHandler({HttpRequestMethodNotSupportedException.class})
    public ResponseEntity<ErrorResponse> handleHttpRequestMethodNotSupportedErrors(Exception ex) {

        log.warn("Метод не поддерживается: {}", ex.getMessage());
        log.debug("Метод не поддерживается", ex);

        return createErrorResponse(HttpStatus.METHOD_NOT_ALLOWED,
                "Метод не поддерживается",
                ex.getMessage());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound(NoResourceFoundException ex) {
        log.warn("Ресурс не найден: {}", ex.getMessage());
        log.debug("Ресурс не найден", ex);
        return createErrorResponse(HttpStatus.NOT_FOUND,
                "Ресурс не найден",
                "Запрашиваемый ресурс не найден");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleAllErrors(Exception ex) {
        log.error("Внутренняя ошибка сервера: {}", ex.getMessage());
        log.debug("Внутренняя ошибка сервера:", ex);

        return createErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка сервера",
                "Внутренняя ошибка сервера");
    }

    private ResponseEntity<ErrorResponse> createErrorResponse(HttpStatus status,
                                                              String reason,
                                                              String message) {
        return ResponseEntity
                .status(status)
                .body(ErrorResponse.builder()
                        .status(status.name())
                        .reason(reason)
                        .message(message)
                        .timestamp(LocalDateTime.now())
                        .build()
                );
    }

    private ResponseEntity<ErrorResponse> createErrorResponse(HttpStatus status,
                                                              String reason,
                                                              String message,
                                                              List<String> errors) {
        return ResponseEntity
                .status(status)
                .body(ErrorResponse.builder()
                        .status(status.name())
                        .reason(reason)
                        .message(message)
                        .errors(errors)
                        .timestamp(LocalDateTime.now())
                        .build()
                );
    }
}
