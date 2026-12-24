package com.aneto.registo_horas_service.planos.service;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class StudioMediaTest {
    private static final String HEADER="exercise_id,exercise_name,filename,review_file,status,duration,sha256\n";
    private static final String ROW="0,\"Teste, DEV\",clip.mp4,check.mp4,PENDING_PROFESSIONAL_REVIEW,1.5,"+"a".repeat(64);

    @Test void idZeroAndQuotedName() throws Exception {
        var row=StudioMedia.parse(HEADER+ROW);
        assertEquals(0,row.id());
        assertEquals("Teste, DEV",row.name());
    }
    @Test void noPreapprovalOrInvalidMetadata(){
        for(String invalid:new String[]{ROW.replace("PENDING_PROFESSIONAL_REVIEW","CONTENT_VERIFIED"),
                ROW.replace("1.5","NaN"),ROW.replace("clip.mp4","../clip.mp4"),ROW+"b",ROW+"\n"+ROW})
            assertThrows(IllegalArgumentException.class,()->StudioMedia.parse(HEADER+invalid));
    }
    @Test void rejectBadFileBeforeProbe() throws Exception {
        var row=StudioMedia.parse(HEADER+ROW);
        for(String mime:new String[]{"text/plain","video/mp4"}){
            var bad=new MockMultipartFile("video","clip.mp4",mime,new byte[50]);
            assertThrows(IllegalArgumentException.class,()->StudioMedia.validate(row,bad));
        }
    }
}