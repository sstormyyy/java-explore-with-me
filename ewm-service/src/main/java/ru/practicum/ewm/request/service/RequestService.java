package ru.practicum.ewm.request.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.event.enums.EventState;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.service.EventService;
import ru.practicum.ewm.exception.ConflictException;
import ru.practicum.ewm.exception.NotFoundException;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateRequest;
import ru.practicum.ewm.request.dto.EventRequestStatusUpdateResult;
import ru.practicum.ewm.request.dto.ParticipationRequestDto;
import ru.practicum.ewm.request.enums.RequestStatus;
import ru.practicum.ewm.request.mapper.RequestMapper;
import ru.practicum.ewm.request.model.ParticipationRequest;
import ru.practicum.ewm.request.repository.RequestRepository;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.service.UserService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RequestService {
    private final RequestRepository requestRepository;
    private final UserService userService;
    private final EventService eventService;

    @Transactional
    public ParticipationRequestDto create(Long userId, Long eventId) {
        User user = userService.getUserOrThrow(userId);
        Event event = eventService.getEventOrThrow(eventId);

        if (event.getInitiator().getId().equals(userId)) {
            throw new ConflictException("Initiator cannot request participation in own event");
        }
        if (event.getState() != EventState.PUBLISHED) {
            throw new ConflictException("Cannot participate in unpublished event");
        }
        if (requestRepository.existsByEventIdAndRequesterId(eventId, userId)) {
            throw new ConflictException("Request already exists");
        }
        if (event.getParticipantLimit() > 0 && event.getConfirmedRequests() >= event.getParticipantLimit()) {
            throw new ConflictException("Participant limit reached");
        }

        RequestStatus status = (!event.getRequestModeration() || event.getParticipantLimit() == 0)
                ? RequestStatus.CONFIRMED : RequestStatus.PENDING;

        ParticipationRequest request = ParticipationRequest.builder()
                .created(LocalDateTime.now())
                .event(event)
                .requester(user)
                .status(status)
                .build();

        request = requestRepository.save(request);
        if (status == RequestStatus.CONFIRMED) {
            event.setConfirmedRequests(event.getConfirmedRequests() + 1);
        }
        return RequestMapper.toDto(request);
    }

    public List<ParticipationRequestDto> getUserRequests(Long userId) {
        userService.getUserOrThrow(userId);
        return requestRepository.findByRequesterId(userId).stream()
                .map(RequestMapper::toDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public ParticipationRequestDto cancel(Long userId, Long requestId) {
        ParticipationRequest request = requestRepository.findByIdAndRequesterId(requestId, userId)
                .orElseThrow(() -> new NotFoundException("Request with id=" + requestId + " was not found"));
        if (request.getStatus() == RequestStatus.CONFIRMED) {
            Event event = request.getEvent();
            event.setConfirmedRequests(Math.max(0L, event.getConfirmedRequests() - 1));
        }
        request.setStatus(RequestStatus.CANCELED);
        return RequestMapper.toDto(requestRepository.save(request));
    }

    public List<ParticipationRequestDto> getEventRequests(Long userId, Long eventId) {
        eventService.getUserEvent(userId, eventId); // checks ownership
        return requestRepository.findByEventId(eventId).stream()
                .map(RequestMapper::toDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public EventRequestStatusUpdateResult updateStatus(Long userId, Long eventId,
                                                       EventRequestStatusUpdateRequest update) {
        Event event = eventService.getEventOrThrow(eventId);
        if (!event.getInitiator().getId().equals(userId)) {
            throw new NotFoundException("Event with id=" + eventId + " was not found");
        }

        List<ParticipationRequest> requests = requestRepository.findByIdInAndEventId(update.getRequestIds(), eventId);
        if (requests.size() != update.getRequestIds().size()) {
            throw new NotFoundException("Some requests were not found");
        }

        List<ParticipationRequestDto> confirmed = new ArrayList<>();
        List<ParticipationRequestDto> rejected = new ArrayList<>();
        Set<ParticipationRequest> toSave = new HashSet<>(requests);

        if (update.getStatus() == RequestStatus.REJECTED) {
            for (ParticipationRequest r : requests) {
                if (r.getStatus() != RequestStatus.PENDING) {
                    throw new ConflictException("Request must be PENDING");
                }
                r.setStatus(RequestStatus.REJECTED);
                rejected.add(RequestMapper.toDto(r));
            }
        } else if (update.getStatus() == RequestStatus.CONFIRMED) {
            long limit = event.getParticipantLimit();
            long confirmedCount = event.getConfirmedRequests();

            for (ParticipationRequest r : requests) {
                if (r.getStatus() != RequestStatus.PENDING) {
                    throw new ConflictException("Request must be PENDING");
                }
                if (limit > 0 && confirmedCount >= limit) {
                    r.setStatus(RequestStatus.REJECTED);
                    rejected.add(RequestMapper.toDto(r));
                } else {
                    r.setStatus(RequestStatus.CONFIRMED);
                    confirmedCount++;
                    confirmed.add(RequestMapper.toDto(r));
                }
            }
            event.setConfirmedRequests(confirmedCount);

            // When limit is reached — reject all remaining PENDING requests of this event
            if (limit > 0 && confirmedCount >= limit) {
                List<ParticipationRequest> remainingPending = requestRepository.findByEventId(eventId).stream()
                        .filter(r -> r.getStatus() == RequestStatus.PENDING)
                        .filter(r -> !toSave.contains(r)) // not already processed above
                        .collect(Collectors.toList());
                for (ParticipationRequest r : remainingPending) {
                    r.setStatus(RequestStatus.REJECTED);
                    rejected.add(RequestMapper.toDto(r));
                    toSave.add(r);
                }
            }
        }

        requestRepository.saveAll(toSave);
        return EventRequestStatusUpdateResult.builder()
                .confirmedRequests(confirmed)
                .rejectedRequests(rejected)
                .build();
    }
}
