package com.Projects.SmartRailApplication.booking.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.BookingSeat;
import com.Projects.SmartRailApplication.booking.Entities.SeatReservation;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.booking.Entities.enums.ReservationStatus;
import com.Projects.SmartRailApplication.booking.dto.ReservationRequest;
import com.Projects.SmartRailApplication.booking.dto.ReservationResponse;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.booking.repository.bookingSeatRepository;
import com.Projects.SmartRailApplication.booking.repository.seatReservationRepository;
import com.Projects.SmartRailApplication.train.Entities.RouteStop;
import com.Projects.SmartRailApplication.train.Repository.routeStopRepository;
import com.Projects.SmartRailApplication.train.Repository.seatRepository;

import com.Projects.SmartRailApplication.api.exception.BusinessRuleViolationException;
import com.Projects.SmartRailApplication.api.exception.ResourceNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor 
@Service 
public class SeatReservationServiceImpl implements SeatReservationService{

    private final seatReservationRepository reserveRepository;
    private final seatRepository seatRepository;
    private final bookingSeatRepository bookingseatRepository;
    private final bookingRepository bookingRepository;
    private final routeStopRepository routeStopRepository;
    

    @Transactional 
    public ReservationResponse reserveSeat(Long userId,ReservationRequest request) throws BusinessRuleViolationException{

        BookingSeat bookingSeat = bookingseatRepository.findById(request.bookingSeatId()).orElseThrow(
            ()->new ResourceNotFoundException("Booking seat not found with ID: " + request.bookingSeatId()));

        
        Booking booking = bookingRepository.findByIdForUpdate(bookingSeat.getBookingId().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found with ID: " + bookingSeat.getBookingId().getId()));
        if(booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT){
            throw new BusinessRuleViolationException("Booking is not in a state that allows seat reservation");
        }
        if (!booking.getUser().getId().equals(userId)) {
            throw new BusinessRuleViolationException("Booking does not belong to the authenticated user");
        }

        if(request.journeyDate() ==null ||
            request.fromStopSequence() == null || 
           request.toStopSequence() == null || 
           request.fromStopSequence()>=request.toStopSequence() ||
            request.journeyDate().isBefore(LocalDate.now())){
                throw new IllegalArgumentException("Invalid journey segment");
           }
        if(!request.journeyDate().isEqual(booking.getTravelDateTime())){
            throw new BusinessRuleViolationException("Journey segment is outside the booking range");
        }
        RouteStop source = routeStopRepository
                            .findByTrain_IdAndStation_Id(
                            booking.getTrain().getId(),
                            booking.getSourceStation().getId())
                            .orElseThrow(() -> new BusinessRuleViolationException(
                            "Booking source is not on the train route"));

        RouteStop destination = routeStopRepository
            .findByTrain_IdAndStation_Id(
                booking.getTrain().getId(),
                booking.getDestinationStation().getId())
            .orElseThrow(() -> new BusinessRuleViolationException(
                "Booking destination is not on the train route"));

        if (!request.fromStopSequence().equals(source.getStopSequence())
                || !request.toStopSequence().equals(destination.getStopSequence())) {
            throw new BusinessRuleViolationException(
                "Reservation segment does not match the booking route");
        }
        
        
        
        Long seatId = bookingSeat.getSeatId().getId();

        seatRepository.findByIdForUpdate(seatId).
                        orElseThrow(()->new ResourceNotFoundException("Seat not found with ID: " + seatId));

        LocalDateTime now = LocalDateTime.now();

        boolean alreadyReserved = reserveRepository.existsConflictingReservation
                                    (seatId, request.journeyDate(), request.fromStopSequence(),
                                     request.toStopSequence(), ReservationStatus.CONFIRMED, ReservationStatus.HELD, now);
        if(alreadyReserved){
            throw new BusinessRuleViolationException("Seat is not available for the journey");
        }
        if(reserveRepository.existsByBookingSeatId(bookingSeat.getId())){
            throw new BusinessRuleViolationException("Seat reservation already exists for this booking seat");
        }

        SeatReservation reservation = new SeatReservation();
        reservation.setSeatId(seatId);
        reservation.setBookingSeat(bookingSeat);
        reservation.setJourneyDate(request.journeyDate());
        reservation.setFromStopSequence(request.fromStopSequence());
        reservation.setToStopSequence(request.toStopSequence());
        reservation.setStatus(ReservationStatus.HELD);
        reservation.setExpiresAt(now.plusMinutes(10));

        SeatReservation saved = reserveRepository.save(reservation);
        return toResponse(saved);
    }

    @Override
    public boolean isSeatReserved(Long seatId, LocalDate travelDate, Long fromStopSequence, Long toStopSequence) {
        LocalDateTime now = LocalDateTime.now();
        return reserveRepository.existsConflictingReservation(seatId, travelDate, fromStopSequence, toStopSequence, ReservationStatus.CONFIRMED, ReservationStatus.HELD, now);
    }
    @Override 
    @Transactional 
    public void confirmedBookingAfterPayment(Booking booking){
        List<SeatReservation> reservations = reserveRepository.findByBookingId(booking.getId());

        for(SeatReservation reservation : reservations){
            reservation.confirm();
            reservation.getBookingSeat().setBookingStatus(BookingStatus.CONFIRMED);
        }

        booking.setBookingStatus(BookingStatus.CONFIRMED);
        reserveRepository.saveAll(reservations);
        bookingRepository.save(booking);
    }

    @Override
    @Transactional
    public boolean cancelSeatReservation(Long userId, Long bookingSeatId) {
        SeatReservation reservation = reserveRepository.findByBookingSeatIdForUpdate(bookingSeatId)
                .orElseThrow(() -> new ResourceNotFoundException("Seat reservation not found for booking seat ID: " + bookingSeatId));

        if (!reservation.getBookingSeat().getBookingId().getUser().getId().equals(userId)) {
            throw new IllegalArgumentException("User is not the owner of this reservation.");
        }

        reservation.cancel();
        reservation.getBookingSeat().setBookingStatus(BookingStatus.CANCELLED);
        reserveRepository.save(reservation);
        return true;
    }

    @Override
    @Transactional
    public boolean expiredReservation(Long reservationId) {
        SeatReservation reservation = reserveRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Reservation not found with ID: " + reservationId));

        if (reservation.getStatus() == ReservationStatus.HELD && reservation.getExpiresAt().isBefore(LocalDateTime.now())) {
            reservation.setStatus(ReservationStatus.EXPIRED);
            reservation.setExpiresAt(null);
            reserveRepository.save(reservation);
            Long bookingId = reservation.getBookingSeat().getBookingId().getId();
            expireBookingIfAllReservationsExpired(bookingId);
            return true;
        }
        return false;
    }

    private void expireBookingIfAllReservationsExpired(Long bookingId) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId).
                orElseThrow(() -> new ResourceNotFoundException("Booking not found with ID: " + bookingId));
        if(booking.getBookingStatus() != BookingStatus.PENDING_PAYMENT){
            return;
        }
        long totalReservations = reserveRepository.countActiveCountHold(bookingId, ReservationStatus.HELD, LocalDateTime.now());
        if(totalReservations == 0){
            booking.setBookingStatus(BookingStatus.EXPIRED);
        }
    }
    private ReservationResponse toResponse(
            SeatReservation reservation) {

        return new ReservationResponse(
                reservation.getId(),
                reservation.getBookingSeat().getId(),
                reservation.getJourneyDate(),
                reservation.getFromStopSequence(),
                reservation.getToStopSequence(),
                reservation.getStatus(),
                reservation.getExpiresAt()
        );
    }
 
}
