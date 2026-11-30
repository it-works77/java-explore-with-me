package ru.practicum.ewm.compilation;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import ru.practicum.ewm.common.exception.EntityAlreadyExistsException;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.compilation.dto.CompilationResponseDto;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CompilationAdminController.class)
class CompilationAdminControllerTest {

    private static final String VALID_BODY = "{\"title\":\"Летние концерты\","
            + "\"events\":[1,2],\"pinned\":true}";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CompilationService compilationService;

    @Test
    void add_validBody_returns201() throws Exception {
        when(compilationService.add(any()))
                .thenReturn(CompilationResponseDto.builder().id(1L).title("Летние концерты").pinned(true).build());

        mockMvc.perform(post("/admin/compilations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.title").value("Летние концерты"))
                .andExpect(jsonPath("$.pinned").value(true));
    }

    @Test
    void add_blankTitle_returns400() throws Exception {
        mockMvc.perform(post("/admin/compilations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0]", containsString("Field: title")));

        verify(compilationService, never()).add(any());
    }

    @Test
    void add_titleLongerThan50_returns400() throws Exception {
        mockMvc.perform(post("/admin/compilations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + "x".repeat(51) + "\"}"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).add(any());
    }

    @Test
    void add_duplicateTitle_returns409() throws Exception {
        when(compilationService.add(any()))
                .thenThrow(new EntityAlreadyExistsException("Подборка уже существует"));

        mockMvc.perform(post("/admin/compilations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isConflict());
    }

    @Test
    void update_validBody_returns200() throws Exception {
        when(compilationService.update(eq(1L), any()))
                .thenReturn(CompilationResponseDto.builder().id(1L).title("Новое имя").build());

        mockMvc.perform(patch("/admin/compilations/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Новое имя\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Новое имя"));
    }

    @Test
    void update_unknownCompilation_returns404() throws Exception {
        when(compilationService.update(eq(999L), any()))
                .thenThrow(new EntityNotFoundException("Подборка не найдена"));

        mockMvc.perform(patch("/admin/compilations/999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pinned\":true}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_nonPositiveId_returns400() throws Exception {
        mockMvc.perform(patch("/admin/compilations/0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pinned\":true}"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).update(anyLong(), any());
    }

    @Test
    void update_blankTitle_returns400() throws Exception {
        mockMvc.perform(patch("/admin/compilations/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).update(anyLong(), any());
    }

    @Test
    void delete_existingCompilation_returns204() throws Exception {
        mockMvc.perform(delete("/admin/compilations/1"))
                .andExpect(status().isNoContent());

        verify(compilationService).delete(1L);
    }

    @Test
    void delete_unknownCompilation_returns404() throws Exception {
        doThrow(new EntityNotFoundException("Подборка не найдена"))
                .when(compilationService).delete(999L);

        mockMvc.perform(delete("/admin/compilations/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void delete_nonPositiveId_returns400() throws Exception {
        mockMvc.perform(delete("/admin/compilations/0"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).delete(anyLong());
    }
}
