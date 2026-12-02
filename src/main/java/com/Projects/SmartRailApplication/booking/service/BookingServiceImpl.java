package com.Projects.SmartRailApplication.booking.service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;

import com.Projects.SmartRailApplication.auth.entities.CustomUserDetails;
import com.Projects.SmartRailApplication.auth.entities.User;
import com.Projects.SmartRailApplication.booking.Entities.Booking;
import com.Projects.SmartRailApplication.booking.Entities.BookingSeat;
import com.Projects.SmartRailApplication.booking.Entities.enums.BookingStatus;
import com.Projects.SmartRailApplication.booking.dto.ReservationRequest;
import com.Projects.SmartRailApplication.booking.dto.bookingReponse;
import com.Projects.SmartRailApplication.booking.dto.bookingRequest;
import com.Projects.SmartRailApplication.booking.repository.bookingRepository;
import com.Projects.SmartRailApplication.train.Entities.Coach;
import com.Projects.SmartRailApplication.train.Entities.Fare;
import com.Projects.SmartRailApplication.train.Entities.RouteStop;
import com.Projects.SmartRailApplication.train.Entities.Seat;
import com.Projects.SmartRailApplication.train.Entities.Station;
import com.Projects.SmartRailApplication.train.Entities.train;
import com.Projects.SmartRailApplication.train.Repository.*;

import com.Projects.SmartRailApplication.api.exception.ResourceNotFoundException;
import jakarta.persistence.EntityNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;

@Service 
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingServices {

    
    private final stationRepository stationRepository; 
    private final trainRepository trainRepository;
    private final routeStopRepository routeStopRepository;
    private final seatRepository seatRepository;
    private final fareRepository fareRepository;
    private final bookingRepository bookingRepository;
    private final SeatReservationService seatReservationService;


    @Override
    @Transactional 
    public bookingReponse createBooking(bookingRequest bookingRequest,User user) throws EntityNotFoundException {
        train train = trainRepository.findById(bookingRequest.getTrain_id()).orElseThrow(() -> new ResourceNotFoundException("Train not found with ID: " + bookingRequest.getTrain_id()));
        Station SourceStation = stationRepository.findById(bookingRequest.getSource_station_id()).orElseThrow(() -> new ResourceNotFoundException("Source station not found with ID: " + bookingRequest.getSource_station_id()));
        Station DestinationStation = stationRepository.findById(bookingRequest.getDestination_station_id()).orElseThrow(() -> new ResourceNotFoundException("Destination station not found with ID: " + bookingRequest.getDestination_station_id()));
        if(SourceStation.getId().equals(DestinationStation.getId())) {
            throw new IllegalArgumentException("Source and destination stations cannot be the same.");
        }

        RouteStop sourceRouteStop = routeStopRepository.findByTrain_IdAndStation_Id(bookingRequest.getTrain_id(), bookingRequest.getSource_station_id())
                .orElseThrow(() -> new ResourceNotFoundException("Source station is not part of the train's route."));
        
        RouteStop destinationRouteStop = routeStopRepository.findByTrain_IdAndStation_Id(bookingRequest.getTrain_id(), bookingRequest.getDestination_station_id())
                .orElseThrow(() -> new ResourceNotFoundException("Destination station is not part of the train's route."));
        
        if(sourceRouteStop.getStopSequence() >= destinationRouteStop.getStopSequence()) {
            throw new IllegalArgumentException("Source station must come before destination station in the train's route");
        }

        List<Long> seatIds = bookingRequest.getSeatIds();
        if(seatIds == null || seatIds.isEmpty()) {
            throw new IllegalArgumentException("At least one seat must be selected for booking.");
        } else if(new HashSet<>(seatIds).size() != seatIds.size()) {
            throw new IllegalArgumentException("Duplicate seat IDs found in the booking request.");
        }
        Booking booking = new Booking();
        booking.setUser(user); 
        booking.setTrain(train);
        booking.setSourceStation(SourceStation);
        booking.setDestinationStation(DestinationStation);
        booking.setTravelDateTime(bookingRequest.getTravelDateTime());
        booking.setBookingStatus(BookingStatus.PENDING_PAYMENT);
        booking.setTotalPrice(BigDecimal.ZERO);

        seatIds=seatIds.stream()
               .sorted()
               .toList();
        for(Long seatId : seatIds) {
            Seat seat = seatRepository.findById(seatId).orElseThrow(() -> new ResourceNotFoundException("Seat not found with ID: " + seatId));
            //  if(seat.getSeatStatus().equals(SeatStatus))
            Coach coach = seat.getCoachId();
            
            if(!coach.getTrainId().getId().equals(train.getId())) {
                throw new IllegalArgumentException("Seat with ID: " + seatId + " does not belong to the selected train.");
            }
            Fare fare = fareRepository.findByTrainId_IdAndCoachTypeAndSourceStationid_IdAndDestinationStationid_Id(
                train.getId(),
                coach.getCoachType(), 
                SourceStation.getId(), 
                DestinationStation.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                    "Fare not found for the selected seat type."));


            BookingSeat bookingSeat = new BookingSeat();
            bookingSeat.setBookingId(booking);
            bookingSeat.setSeatId(seat);
            bookingSeat.setPrice(fare.getFareAmount());
            bookingSeat.setBookingStatus(BookingStatus.PENDING_PAYMENT);


            booking.addBookingSeat(bookingSeat);
            booking.setTotalPrice(
                booking.getTotalPrice().add(fare.getFareAmount()));
        }
        
        booking = bookingRepository.save(booking);

        List<BookingSeat> sortedBookingSeats =
        booking.getBookingSeats().stream()
                .sorted(Comparator.comparing(
                        bookingSeat -> bookingSeat.getSeatId().getId()
                ))
                .toList();

        for(BookingSeat bookingSeat : sortedBookingSeats){
            seatReservationService.reserveSeat(user.getId(),new ReservationRequest(
                                                    bookingSeat.getId(),
                                                    bookingRequest.getTravelDateTime(),
                                                    sourceRouteStop.getStopSequence(),
                                                destinationRouteStop.getStopSequence()));
        }
        return mapToBookingResponse(booking);

    }


    public bookingReponse getBookingById(Long userId, Long id){
        Booking booking  = bookingRepository.findByIdAndUser_Id(id, userId);
        if (booking == null) {
            throw new ResourceNotFoundException("Booking not found with ID: " + id);
        }
        return mapToBookingResponse(booking);
    }
    public List<bookingReponse> getBookingByUser(CustomUserDetails userDetails){
        List<Booking> booking = bookingRepository.findByUserId_Id(userDetails.getUser().getId());
        return booking.stream().map(this::mapToBookingResponse).toList();
    }

    private bookingReponse mapToBookingResponse(Booking booking) {
        bookingReponse response = new bookingReponse();
        response.setBookingId(booking.getId());
        response.setUser_id(booking.getUser().getId());
        response.setTrain_id(booking.getTrain().getId());
        response.setTravelDateTime(booking.getTravelDateTime());
        response.setBookingStatus(booking.getBookingStatus());
        response.setTotalPrice(booking.getTotalPrice());
        response.setBookingSeats(booking.getBookingSeats());
        return response;
    }
    
}
