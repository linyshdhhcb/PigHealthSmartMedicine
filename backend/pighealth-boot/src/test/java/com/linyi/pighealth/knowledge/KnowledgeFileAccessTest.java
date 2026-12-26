package com.linyi.pighealth.knowledge;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.knowledge.mapper.KnowledgeServiceMapper;
import com.linyi.pighealth.knowledge.service.impl.KnowledgeServiceImpl;
import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class KnowledgeFileAccessTest {
    private final Access access = mock(Access.class);
    private final KnowledgeServiceMapper files = mock(KnowledgeServiceMapper.class);
    private final KnowledgeStorage storage = mock(KnowledgeStorage.class);
    private final KnowledgeServiceImpl library = new KnowledgeServiceImpl(access, files, storage);
    private final UUID farm = UUID.randomUUID(), file = UUID.randomUUID();
    private final Access.User user = new Access.User(UUID.randomUUID(), UUID.randomUUID(),
            "fixture", false, farm, 1L, null);

    @Test
    void configuredObjectStoreClientCanBeConstructedWithoutNetworkAccess() {
        assertThat(new KnowledgeStorage("http://127.0.0.1:19000", "fixture",
                UUID.randomUUID().toString(), "fixture-bucket")).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, KnowledgeFormats.MAX_BYTES + 1L})
    void emptyAndOversizedDocumentsAreDeniedBeforeMaterializingBytes(long size) throws Exception {
        when(access.farm(farm, true)).thenReturn(new Access.Scope(user, farm, true, List.of()));
        var part = mock(MultipartFile.class);
        when(part.getSize()).thenReturn(size);
        when(part.getBytes()).thenReturn(new byte[0]);
        assertThatThrownBy(() -> library.upload(farm, part)).isInstanceOf(ApiError.class)
                .hasMessage("DOCUMENT_SIZE");
        verify(part, never()).getBytes();
        verify(part, never()).getInputStream();
        verifyNoInteractions(files, storage);
    }

    @Test
    void declaredSizeCannotOverrideTheActualUploadLimit() throws Exception {
        when(access.farm(farm, true)).thenReturn(new Access.Scope(user, farm, true, List.of()));
        var part = mock(MultipartFile.class);
        var input = new java.io.ByteArrayInputStream(new byte[KnowledgeFormats.MAX_BYTES + 2]);
        when(part.getSize()).thenReturn(1L);
        when(part.getOriginalFilename()).thenReturn("sample.txt");
        when(part.getInputStream()).thenReturn(input);
        assertThatThrownBy(() -> library.upload(farm, part)).isInstanceOf(ApiError.class)
                .hasMessage("DOCUMENT_SIZE");
        assertThat(input.available()).isEqualTo(1);
        verifyNoInteractions(files, storage);
    }

    @Test
    void acceptedUploadUsesGeneratedFarmScopedKeyAndVerifiedBytes() throws Exception {
        when(access.farm(farm, true)).thenReturn(new Access.Scope(user, farm, true, List.of()));
        byte[] bytes = "sample text".getBytes(StandardCharsets.UTF_8);
        String digest = KnowledgeStorage.digest(bytes);
        when(access.command(eq(user), eq(farm), eq(digest + "txt"), isNull(), any()))
                .thenAnswer(call -> call.<Supplier<UUID>>getArgument(4).get());
        var response = (Map<?, ?>) library.upload(farm,
                new MockMultipartFile("file", "sample.txt", "text/plain", bytes));
        var id = (UUID) response.get("id");
        assertThat(id).isNotNull();
        verify(storage).put(farm + "/original/" + id, bytes);
        verify(files).insertFile(id, farm, user.id(), digest, bytes.length, "txt");
    }

    @Test
    void lookupIsScopedAndAnUnauthorizedPreviewNeverReadsStorage() {
        when(access.farm(farm, false)).thenReturn(new Access.Scope(user, farm, false, List.of()));
        assertThatThrownBy(() -> library.download(farm, file, true, "binary")).hasMessage("ACTION_FORBIDDEN");
        verifyNoInteractions(files, storage);
        when(access.farm(farm, false)).thenReturn(new Access.Scope(user, farm, true, List.of()));
        assertThatThrownBy(() -> library.download(farm, file, true, "binary")).hasMessage("NOT_FOUND");
        verify(files).findFile(farm, file);
        verifyNoInteractions(storage);

        var bytes = "<p>sample</p>".getBytes(StandardCharsets.UTF_8);
        String hash = KnowledgeStorage.digest(bytes);
        when(files.findFile(farm, file)).thenReturn(List.of(Map.of("digest", hash, "extension", "html")));
        when(storage.original(farm, file, hash)).thenReturn(bytes);
        var preview = library.download(farm, file, true, "binary");
        assertThat(preview.getBody()).isEqualTo(bytes);
        assertThat(preview.getHeaders().getContentType().toString()).isEqualTo("text/plain");
        assertThat(preview.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(preview.getHeaders().getFirst("Content-Security-Policy")).contains("sandbox");
        assertThat(preview.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(access).audit(user, farm, "DOWNLOAD_KNOWLEDGE_FILE", file, null);
    }
}
