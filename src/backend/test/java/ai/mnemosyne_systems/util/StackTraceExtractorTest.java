/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

package ai.mnemosyne_systems.util;

import ai.mnemosyne_systems.model.Attachment;
import ai.mnemosyne_systems.util.StackTraceExtractor.ExtractedStackTrace;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StackTraceExtractorTest {

    @Test
    void extractsAndCanonicalizesJavaStackTracesAcrossBodyAndAttachment() {
        String body = """
                We hit this crash in production:
                ```
                java.lang.NullPointerException: Cannot invoke "Object.toString()"
                    at com.example.service.OrderService.process(OrderService.java:84)
                    at com.example.web.OrderController.submit(OrderController.java:41)
                Caused by: java.lang.IllegalStateException: Missing item @1a2b3c4d
                    at com.example.repo.OrderRepo.load(OrderRepo.java:19)
                ```
                """;
        String logFile = """
                2026-12-10 14:22:01,123 ERROR [http-nio-8080-exec-7] java.lang.NullPointerException: Cannot invoke "Object.toString()"
                    at com.example.service.OrderService.process(OrderService.java:84)
                    at com.example.web.OrderController.submit(OrderController.java:41)
                Caused by: java.lang.IllegalStateException: Missing item @deadbeef
                    at com.example.repo.OrderRepo.load(OrderRepo.java:19)
                """;
        Attachment logAttachment = new Attachment();
        logAttachment.name = "server.log";
        logAttachment.mimeType = "text/plain";
        logAttachment.data = logFile.getBytes(StandardCharsets.UTF_8);

        List<ExtractedStackTrace> fromBody = StackTraceExtractor.extract(body, List.of());
        List<ExtractedStackTrace> fromAttachment = StackTraceExtractor.extract("See attached log.",
                List.of(logAttachment));

        Assertions.assertEquals(1, fromBody.size());
        Assertions.assertEquals(1, fromAttachment.size());
        Assertions.assertEquals(fromBody.get(0).fingerprint(), fromAttachment.get(0).fingerprint());
    }

    @Test
    void extractsPythonAndJavaScriptAndGoTraces() {
        String pythonTrace = """
                Traceback (most recent call last):
                  File "/app/worker.py", line 42, in run
                    process(item)
                  File "/app/processor.py", line 17, in process
                    return item["id"]
                KeyError: 'id'
                """;
        String jsTrace = """
                TypeError: Cannot read properties of undefined (reading 'name')
                    at renderProfile (/src/pages/Profile.tsx:24:15)
                    at App (http://localhost:5173/src/App.tsx:10:3)
                """;
        String goTrace = """
                panic: runtime error: invalid memory address or nil pointer dereference
                goroutine 1 [running]:
                main.handleRequest(0xc000010250)
                \t/srv/app/main.go:88 +0x45
                main.main()
                \t/srv/app/main.go:22 +0x19
                """;

        Assertions.assertEquals(1, StackTraceExtractor.extract(pythonTrace, List.of()).size());
        Assertions.assertEquals(1, StackTraceExtractor.extract(jsTrace, List.of()).size());
        Assertions.assertEquals(1, StackTraceExtractor.extract(goTrace, List.of()).size());
    }

    @Test
    void ignoresProseAndBinaryAttachments() {
        String prose = """
                Hello team,
                Please check at home (123) or look at the order screen.
                Thanks!
                """;
        Attachment binary = new Attachment();
        binary.name = "crash.png";
        binary.mimeType = "image/png";
        binary.data = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x00, 0x01 };

        Assertions.assertTrue(StackTraceExtractor.extract(prose, List.of(binary)).isEmpty());
    }
}
