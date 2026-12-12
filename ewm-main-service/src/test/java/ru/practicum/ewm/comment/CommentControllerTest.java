package ru.practicum.ewm.comment;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.practicum.ewm.comment.dto.CommentRequestDto;
import ru.practicum.ewm.comment.dto.CommentResponseDto;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.common.exception.EntityUpdateForbiddenException;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {CommentController.class, CommentPublicController.class, CommentAdminController.class})
class CommentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CommentService commentService;

    @Test
    void add_validBody_returns201() throws Exception {
        when(commentService.add(eq(5L), eq(1L), any(CommentRequestDto.class))).thenReturn(response());

        mockMvc.perform(post("/users/1/comments")
                        .param("eventId", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Нормальный комментарий\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.text").value("Текст"))
                .andExpect(jsonPath("$.authorId").value(1))
                .andExpect(jsonPath("$.eventId").value(5));

        verify(commentService).add(eq(5L), eq(1L), any(CommentRequestDto.class));
    }

    @Test
    void add_blankText_returns400() throws Exception {
        mockMvc.perform(post("/users/1/comments")
                        .param("eventId", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]", containsString("Field: text")));

        verify(commentService, never()).add(any(), any(), any());
    }

    @Test
    void add_tooLongText_returns400() throws Exception {
        mockMvc.perform(post("/users/1/comments")
                        .param("eventId", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());

        verify(commentService, never()).add(any(), any(), any());
    }

    @Test
    void add_textOfMaxLength_isAccepted() throws Exception {
        when(commentService.add(eq(5L), eq(1L), any(CommentRequestDto.class))).thenReturn(response());

        mockMvc.perform(post("/users/1/comments")
                        .param("eventId", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + "x".repeat(1000) + "\"}"))
                .andExpect(status().isCreated());

        verify(commentService).add(eq(5L), eq(1L), any(CommentRequestDto.class));
    }

    @Test
    void add_ownEvent_returns409() throws Exception {
        when(commentService.add(eq(5L), eq(1L), any(CommentRequestDto.class)))
                .thenThrow(new EntityUpdateForbiddenException("своё событие"));

        mockMvc.perform(post("/users/1/comments")
                        .param("eventId", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Текст\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void add_notPublishedEvent_returns404() throws Exception {
        when(commentService.add(eq(5L), eq(1L), any(CommentRequestDto.class)))
                .thenThrow(new EntityNotFoundException("событие не найдено"));

        mockMvc.perform(post("/users/1/comments")
                        .param("eventId", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Текст\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_validBody_returns200() throws Exception {
        when(commentService.update(eq(3L), eq(1L), any(CommentRequestDto.class))).thenReturn(response());

        mockMvc.perform(patch("/users/1/comments/3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Новый текст\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Текст"));

        verify(commentService).update(eq(3L), eq(1L), any(CommentRequestDto.class));
    }

    @Test
    void update_foreignComment_returns409() throws Exception {
        when(commentService.update(eq(3L), eq(1L), any(CommentRequestDto.class)))
                .thenThrow(new EntityUpdateForbiddenException("чужой комментарий"));

        mockMvc.perform(patch("/users/1/comments/3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Чужой текст\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void delete_ownComment_returns204() throws Exception {
        mockMvc.perform(delete("/users/1/comments/3"))
                .andExpect(status().isNoContent());

        verify(commentService).delete(3L, 1L);
    }

    @Test
    void delete_foreignComment_returns409() throws Exception {
        org.mockito.Mockito.doThrow(new EntityUpdateForbiddenException("чужой комментарий"))
                .when(commentService).delete(3L, 1L);

        mockMvc.perform(delete("/users/1/comments/3"))
                .andExpect(status().isConflict());
    }

    @Test
    void getByAuthor_withoutParams_usesDefaults() throws Exception {
        when(commentService.getAllByAuthorWithPagination(1L, 0, 10)).thenReturn(List.of(response()));

        mockMvc.perform(get("/users/1/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        verify(commentService).getAllByAuthorWithPagination(1L, 0, 10);
    }

    @Test
    void getByAuthor_negativeFrom_returns400() throws Exception {
        mockMvc.perform(get("/users/1/comments").param("from", "-1"))
                .andExpect(status().isBadRequest());

        verify(commentService, never()).getAllByAuthorWithPagination(any(), anyInt(), anyInt());
    }

    @Test
    void getByEvent_published_returnsComments() throws Exception {
        when(commentService.getAllByEventWithPagination(5L, 0, 10)).thenReturn(List.of(response()));

        mockMvc.perform(get("/events/5/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].eventId").value(5));

        verify(commentService).getAllByEventWithPagination(5L, 0, 10);
    }

    @Test
    void getByEvent_notPublished_returns404() throws Exception {
        when(commentService.getAllByEventWithPagination(5L, 0, 10))
                .thenThrow(new EntityNotFoundException("событие не найдено"));

        mockMvc.perform(get("/events/5/comments"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getByEvent_zeroSize_returns400() throws Exception {
        mockMvc.perform(get("/events/5/comments").param("size", "0"))
                .andExpect(status().isBadRequest());

        verify(commentService, never()).getAllByEventWithPagination(any(), anyInt(), anyInt());
    }

    @Test
    void adminDelete_existingComment_returns204() throws Exception {
        mockMvc.perform(delete("/admin/comments/3"))
                .andExpect(status().isNoContent());

        verify(commentService).deleteByAdmin(3L);
    }

    @Test
    void adminDelete_unknownComment_returns404() throws Exception {
        org.mockito.Mockito.doThrow(new EntityNotFoundException("комментарий не найден"))
                .when(commentService).deleteByAdmin(999L);

        mockMvc.perform(delete("/admin/comments/999"))
                .andExpect(status().isNotFound());
    }

    private CommentResponseDto response() {
        return CommentResponseDto.builder()
                .id(3L)
                .text("Текст")
                .authorId(1L)
                .eventId(5L)
                .created(LocalDateTime.of(2026, 12, 1, 12, 0, 0))
                .updated(LocalDateTime.of(2026, 12, 1, 12, 0, 0))
                .build();
    }
}
