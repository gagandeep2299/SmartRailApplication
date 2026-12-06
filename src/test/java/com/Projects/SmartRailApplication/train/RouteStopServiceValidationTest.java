package com.Projects.SmartRailApplication.train;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.Projects.SmartRailApplication.api.exception.ResourceConflictException;
import com.Projects.SmartRailApplication.train.Entities.Station;
import com.Projects.SmartRailApplication.train.Entities.train;
import com.Projects.SmartRailApplication.train.Repository.routeStopRepository;
import com.Projects.SmartRailApplication.train.Repository.stationRepository;
import com.Projects.SmartRailApplication.train.Repository.trainRepository;
import com.Projects.SmartRailApplication.train.Service.RouteStopServiceImpl;
import com.Projects.SmartRailApplication.train.dto.RouteStopRequest;

@ExtendWith(MockitoExtension.class)
class RouteStopServiceValidationTest {
    @Mock private routeStopRepository routeStopRepository;
    @Mock private trainRepository trainRepository;
    @Mock private stationRepository stationRepository;
    @InjectMocks private RouteStopServiceImpl routeStopService;

    @Test
    void rejectsNonPositiveStopSequence() {
        prepareTrainAndStation();
        RouteStopRequest request = request(0L, 1L, null, null);

        assertThrows(IllegalArgumentException.class,
                () -> routeStopService.addRouteStop(1L, request));
        verify(routeStopRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsArrivalAfterDepartureAtSameStop() {
        prepareTrainAndStation();
        RouteStopRequest request = request(2L, 1L,
                LocalTime.of(10, 0), LocalTime.of(9, 0));

        assertThrows(IllegalArgumentException.class,
                () -> routeStopService.addRouteStop(1L, request));
        verify(routeStopRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void rejectsDuplicateStopSequenceForTrain() {
        train train = new train();
        train.setId(1L);
        Station station = new Station();
        station.setId(10L);
        when(trainRepository.findById(1L)).thenReturn(Optional.of(train));
        when(stationRepository.findById(10L)).thenReturn(Optional.of(station));
        when(routeStopRepository.existsByTrain_IdAndStopSequence(1L, 2L)).thenReturn(true);

        assertThrows(ResourceConflictException.class,
                () -> routeStopService.addRouteStop(1L, request(2L, 10L, null, null)));
        verify(routeStopRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    private RouteStopRequest request(Long sequence, Long stationId,
            LocalTime arrival, LocalTime departure) {
        RouteStopRequest request = new RouteStopRequest();
        request.setStopSequence(sequence);
        request.setStationId(stationId);
        request.setArrivalTime(arrival);
        request.setDepartureTime(departure);
        return request;
    }

    private void prepareTrainAndStation() {
        train train = new train();
        train.setId(1L);
        Station station = new Station();
        station.setId(1L);
        when(trainRepository.findById(1L)).thenReturn(Optional.of(train));
        when(stationRepository.findById(1L)).thenReturn(Optional.of(station));
    }
}
