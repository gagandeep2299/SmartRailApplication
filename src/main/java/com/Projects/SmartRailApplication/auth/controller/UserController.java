package com.Projects.SmartRailApplication.auth.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.Projects.SmartRailApplication.auth.service.*;
import lombok.RequiredArgsConstructor;

import com.Projects.SmartRailApplication.auth.dto.UserRegistrationRequest;
import com.Projects.SmartRailApplication.auth.entities.CustomUserDetails;

@RestController 
@RequestMapping ("/api/v1/users")
@RequiredArgsConstructor
public class UserController {
    private final userService userService;
    @PostMapping 
    public ResponseEntity<?> createUser(@RequestBody UserRegistrationRequest userRequest) {
        return ResponseEntity.ok(userService.createUser(userRequest));
    }

    @GetMapping
    public ResponseEntity<?> getUser(@AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok(userService.getUser(user.getUser().getId()));
    }

    @GetMapping ("/email/{email}")
    public ResponseEntity<?> getUserByEmail(@AuthenticationPrincipal CustomUserDetails user,@PathVariable String email) {
        return ResponseEntity.ok(userService.getUserByEmail(user.getUser().getId(),email));
    }

    @PutMapping 
    public ResponseEntity<?> updateUser(@AuthenticationPrincipal CustomUserDetails user, @RequestBody UserRegistrationRequest userRequest) {
        return ResponseEntity.ok(userService.updateUser(user.getUser().getId(), userRequest));
    }
}
