package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;
import com.linyi.pighealth.system.exception.ApiError;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;

class KnowledgeFormatsTest {
    private byte[] fixture(String path) throws Exception {
        try(var in = getClass().getResourceAsStream("/knowledge-formats/"+path)) {
            assertThat(in).as(path).isNotNull();
            return in.readAllBytes();
        }
    }

    @Test void manifestAndStorageValidatorAgreeForEveryAdvertisedFormat() throws Exception {
        assertThat(KnowledgeFormats.manifest().maxBytes()).isEqualTo(8388608);
        var formats = KnowledgeFormats.manifest().formats();
        assertThat(formats).extracting(KnowledgeFormats.Format::extension).doesNotHaveDuplicates();
        for(var f: formats) {
            assertThat(KnowledgeStorage.check("sample."+f.extension(),fixture("sample."+f.extension())))
                .isEqualTo(f.extension());
        }
    }

    @Test void rejectsMalformedAndUnsafeBeforeStorage() throws Exception {
        for(String name: List.of("bad.csv","bad.html","bad.json","bad.rtf","bad.xml","bad.yaml",
            "duplicate.docx","external.docx","fake.docx","fake.pdf","fake.txt","traversal.docx","xlsx-as.docx","symlink.docx")) {
            byte[] bytes=fixture("negative/"+name);
            assertThatThrownBy(()->KnowledgeStorage.check(name,bytes)).as(name)
                .isInstanceOf(ApiError.class).hasMessage("INVALID_DOCUMENT");
        }
        byte[] many=fixture("negative/many.docx");
        assertThatThrownBy(()->KnowledgeStorage.check("many.docx",many)).isInstanceOf(ApiError.class).hasMessage("ARCHIVE_LIMIT");
        byte[] bomb=fixture("negative/bomb.docx");
        assertThatThrownBy(()->KnowledgeStorage.check("bomb.docx",bomb)).isInstanceOf(ApiError.class)
            .hasMessage("ARCHIVE_LIMIT");
        assertThatThrownBy(()->KnowledgeStorage.check("test.eml",new byte[]{1})).isInstanceOf(ApiError.class)
            .hasMessage("INVALID_DOCUMENT");
    }

    @Test void enforcesOriginalNameAndEightMiBLimit() {
        assertThatThrownBy(()->KnowledgeStorage.check("x.txt",new byte[0])).hasMessage("DOCUMENT_SIZE");
        assertThatThrownBy(()->KnowledgeStorage.check("x.txt",new byte[8388609])).hasMessage("DOCUMENT_SIZE");
        byte[] text="valid sample".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(()->KnowledgeStorage.check("../x.txt",text)).hasMessage("INVALID_FILENAME");
        assertThat(KnowledgeStorage.check("UPPER.TXT",text)).isEqualTo("txt");
    }
}
