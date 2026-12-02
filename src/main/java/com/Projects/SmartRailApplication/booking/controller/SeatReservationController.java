package com.Projects.SmartRailApplication.booking.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.Projects.SmartRailApplication.auth.entities.CustomUserDetails;
import com.Projects.SmartRailApplication.booking.dto.ReservationRequest;
import com.Projects.SmartRailApplication.booking.service.SeatReservationService;

import lombok.RequiredArgsConstructor;

@RestController 
@RequestMapping ("/api/v1/reservations")
@RequiredArgsConstructor 
public class SeatReservationController {
    private final SeatReservationService service;

    @PostMapping 
    public ResponseEntity<?> reserveSeat(@AuthenticationPrincipal CustomUserDetails user, @RequestBody ReservationRequest request){
        return ResponseEntity.status(HttpStatus.CREATED).body(service.reserveSeat(user.getUser().getId(),request));
        
    }
}
