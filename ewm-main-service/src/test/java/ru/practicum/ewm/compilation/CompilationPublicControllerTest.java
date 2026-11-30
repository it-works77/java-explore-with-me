package ru.practicum.ewm.compilation;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.practicum.ewm.common.exception.EntityNotFoundException;
import ru.practicum.ewm.compilation.dto.CompilationResponseDto;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CompilationPublicController.class)
class CompilationPublicControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CompilationService compilationService;

    @Test
    void getById_existingCompilation_returns200() throws Exception {
        when(compilationService.getById(2L))
                .thenReturn(CompilationResponseDto.builder().id(2L).title("Летние концерты").pinned(true).build());

        mockMvc.perform(get("/compilations/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.title").value("Летние концерты"));
    }

    @Test
    void getById_unknownCompilation_returns404() throws Exception {
        when(compilationService.getById(999L))
                .thenThrow(new EntityNotFoundException("Подборка не найдена"));

        mockMvc.perform(get("/compilations/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getById_nonNumericId_returns400() throws Exception {
        mockMvc.perform(get("/compilations/abc"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).getById(any());
    }

    @Test
    void getAll_withoutParams_usesDefaults() throws Exception {
        when(compilationService.getAll(null, 0, 10)).thenReturn(List.of());

        mockMvc.perform(get("/compilations"))
                .andExpect(status().isOk());

        verify(compilationService).getAll(null, 0, 10);
    }

    @Test
    void getAll_withFilters_passesThemToService() throws Exception {
        when(compilationService.getAll(true, 5, 2))
                .thenReturn(List.of(CompilationResponseDto.builder().id(1L).title("C").build()));

        mockMvc.perform(get("/compilations")
                        .param("pinned", "true")
                        .param("from", "5")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("C"));

        verify(compilationService).getAll(true, 5, 2);
    }

    @Test
    void getAll_negativeFrom_returns400() throws Exception {
        mockMvc.perform(get("/compilations").param("from", "-1"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).getAll(anyBoolean(), anyInt(), anyInt());
    }

    @Test
    void getAll_zeroSize_returns400() throws Exception {
        mockMvc.perform(get("/compilations").param("size", "0"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).getAll(anyBoolean(), anyInt(), anyInt());
    }

    @Test
    void getAll_nonNumericPinned_returns400() throws Exception {
        mockMvc.perform(get("/compilations").param("pinned", "maybe"))
                .andExpect(status().isBadRequest());

        verify(compilationService, never()).getAll(anyBoolean(), anyInt(), anyInt());
    }

    @Test
    void getAll_pinnedFalse_isPassedAsFalse() throws Exception {
        when(compilationService.getAll(false, 0, 10)).thenReturn(List.of());

        mockMvc.perform(get("/compilations").param("pinned", "false"))
                .andExpect(status().isOk());

        ArgumentCaptor<Boolean> captor = ArgumentCaptor.forClass(Boolean.class);
        verify(compilationService).getAll(captor.capture(), anyInt(), anyInt());
        assertThat(captor.getValue()).isFalse();
    }
}
