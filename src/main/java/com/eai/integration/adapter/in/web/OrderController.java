package com.eai.integration.adapter.in.web;

import com.eai.integration.application.port.in.ReceiveOrderFileUseCase;
import com.eai.integration.application.port.in.ReceiveResult;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final ReceiveOrderFileUseCase useCase;

    @PostMapping(
            consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE},
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> receive(@RequestBody byte[] content) {
        return switch (useCase.receive(content)) {
            case ReceiveResult.Accepted accepted -> ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("fileId", accepted.fileId()));
            case ReceiveResult.InvalidXml invalid -> ResponseEntity.badRequest().body(Map.of("error", "XML 형식이 올바르지 않습니다"));
            case ReceiveResult.QueueFull full -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "처리 대기열이 가득 찼습니다. 잠시 후 다시 보내주세요"));
        };
    }
}
