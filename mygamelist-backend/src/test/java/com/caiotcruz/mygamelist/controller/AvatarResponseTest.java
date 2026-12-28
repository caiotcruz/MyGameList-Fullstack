package com.caiotcruz.mygamelist.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.io.IOException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AvatarResponseTest {
    @RestController
    static class Images {
        @GetMapping(value="/test-image",produces="image/jpeg")
        public void image(HttpServletResponse response) throws IOException {
            response.setContentType("image/jpeg");
            response.setHeader("X-Request-ID","abc");
            response.setContentLength(1234);
            response.getOutputStream().write(1);
            throw new IllegalStateException("private diagnostic");
        }
    }

    @Test void beforeCommitReturnsJsonWithoutImageBytes() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(new Images())
            .setControllerAdvice(new ApiExceptionHandler(null)).build();
        var response=mvc.perform(get("/test-image").accept(MediaType.IMAGE_JPEG))
            .andExpect(status().isInternalServerError())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.requestId").value("abc"))
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
            .andReturn().getResponse();
        assertFalse(response.getContentAsString().contains("private diagnostic"));
        assertNotEquals(1234,response.getContentLength());
    }

    @Test void afterCommitDoesNotAppendJson() throws Exception {
        var res=new org.springframework.mock.web.MockHttpServletResponse();
        res.setContentType("image/jpeg");
        res.getOutputStream().write(1);
        res.flushBuffer();
        assertNull(new ApiExceptionHandler(null).unexpected(new IOException("write failed"),res));
        assertArrayEquals(new byte[]{1},res.getContentAsByteArray());
        assertEquals("image/jpeg",res.getContentType());
    }

    @Test void disconnectedClientNeedsNoSecondWrite() {
        var res=new org.springframework.mock.web.MockHttpServletResponse();
        assertNull(new ApiExceptionHandler(null).unexpected(new IOException("Broken pipe"),res));
        assertEquals(0,res.getContentAsByteArray().length);
    }
}
