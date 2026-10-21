package com.arjun.hotdrop_backend.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class RootController {

    @RequestMapping(value = "/", method = RequestMethod.GET)
    public ResponseEntity<Map<String, String>> rootGet() {
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "name", "HotDrop API",
                "version", "2.0"
        ));
    }

    @RequestMapping(value = "/", method = RequestMethod.HEAD)
    public ResponseEntity<Void> rootHead() {
        return ResponseEntity.ok().build();
    }

    @RequestMapping(value = "/health", method = RequestMethod.GET)
    public ResponseEntity<Map<String, String>> healthGet() {
        return ResponseEntity.ok(Map.of(
                "status", "UP"
        ));
    }

    @RequestMapping(value = "/health", method = RequestMethod.HEAD)
    public ResponseEntity<Void> healthHead() {
        return ResponseEntity.ok().build();
    }
}
