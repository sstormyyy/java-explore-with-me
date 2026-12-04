package ru.practicum.ewm.event.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.category.model.Category;
import ru.practicum.ewm.category.service.CategoryService;
import ru.practicum.ewm.event.dto.*;
import ru.practicum.ewm.event.enums.EventState;
import ru.practicum.ewm.event.enums.StateActionAdmin;
import ru.practicum.ewm.event.enums.StateActionUser;
import ru.practicum.ewm.event.mapper.EventMapper;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.Location;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.exception.BadRequestException;
import ru.practicum.ewm.exception.ConflictException;
import ru.practicum.ewm.exception.NotFoundException;
import ru.practicum.ewm.user.model.User;
import ru.practicum.ewm.user.service.UserService;
import ru.practicum.ewm.util.OffsetBasedPageRequest;
import ru.practicum.stats.client.StatsClient;
import ru.practicum.stats.dto.EndpointHitDto;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventService {
    private final EventRepository eventRepository;
    private final UserService userService;
    private final CategoryService categoryService;
    private final StatsClient statsClient;

    private static final LocalDateTime STATS_START = LocalDateTime.of(2000, 1, 1, 0, 0);

    @Transactional
    public EventFullDto create(Long userId, NewEventDto dto) {
        if (dto.getEventDate().isBefore(LocalDateTime.now().plusHours(2))) {
            throw new BadRequestException("Event date must be at least 2 hours from now");
        }
        User user = userService.getUserOrThrow(userId);
        Category category = categoryService.getCategoryOrThrow(dto.getCategory());
        Event event = EventMapper.toEvent(dto, category, user);
        return EventMapper.toEventFullDto(eventRepository.save(event), 0L);
    }

    public List<EventShortDto> getUserEvents(Long userId, int from, int size) {
        userService.getUserOrThrow(userId);
        return eventRepository.findByInitiatorId(userId, new OffsetBasedPageRequest(from, size)).stream()
                .map(e -> EventMapper.toEventShortDto(e, getViews(e.getId())))
                .collect(Collectors.toList());
    }

    public EventFullDto getUserEvent(Long userId, Long eventId) {
        Event event = eventRepository.findByIdAndInitiatorId(eventId, userId)
                .orElseThrow(() -> new NotFoundException("Event with id=" + eventId + " was not found"));
        return EventMapper.toEventFullDto(event, getViews(eventId));
    }

    @Transactional
    public EventFullDto updateUserEvent(Long userId, Long eventId, UpdateEventUserRequest dto) {
        Event event = eventRepository.findByIdAndInitiatorId(eventId, userId)
                .orElseThrow(() -> new NotFoundException("Event with id=" + eventId + " was not found"));
        if (dto.getEventDate() != null && dto.getEventDate().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("Event date must not be in the past");
        }
        if (event.getState() == EventState.PUBLISHED) {
            throw new ConflictException("Only pending or canceled events can be changed");
        }
        applyUserUpdate(event, dto);
        if (dto.getStateAction() == StateActionUser.CANCEL_REVIEW) {
            event.setState(EventState.CANCELED);
        } else if (dto.getStateAction() == StateActionUser.SEND_TO_REVIEW) {
            event.setState(EventState.PENDING);
        }
        return EventMapper.toEventFullDto(eventRepository.save(event), getViews(eventId));
    }

    public List<EventFullDto> getAdminEvents(List<Long> users, List<String> states, List<Long> categories,
                                             LocalDateTime rangeStart, LocalDateTime rangeEnd, int from, int size) {
        List<EventState> stateEnums = states != null
                ? states.stream().map(EventState::valueOf).collect(Collectors.toList()) : null;
        return eventRepository.findAdminEvents(users, stateEnums, categories, rangeStart, rangeEnd,
                        new OffsetBasedPageRequest(from, size)).stream()
                .map(e -> EventMapper.toEventFullDto(e, getViews(e.getId())))
                .collect(Collectors.toList());
    }

    @Transactional
    public EventFullDto updateAdminEvent(Long eventId, UpdateEventAdminRequest dto) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event with id=" + eventId + " was not found"));
        if (dto.getEventDate() != null && dto.getEventDate().isBefore(LocalDateTime.now())) {
            throw new BadRequestException("Event date must not be in the past");
        }
        if (dto.getStateAction() == StateActionAdmin.PUBLISH_EVENT) {
            if (event.getState() != EventState.PENDING) {
                throw new ConflictException("Cannot publish event not in PENDING state");
            }
            if (event.getEventDate().isBefore(LocalDateTime.now().plusHours(1))) {
                throw new ConflictException("Event date must be at least 1 hour from publish");
            }
            event.setState(EventState.PUBLISHED);
            event.setPublishedOn(LocalDateTime.now());
        } else if (dto.getStateAction() == StateActionAdmin.REJECT_EVENT) {
            if (event.getState() == EventState.PUBLISHED) {
                throw new ConflictException("Cannot reject published event");
            }
            event.setState(EventState.CANCELED);
        }
        applyAdminUpdate(event, dto);
        return EventMapper.toEventFullDto(eventRepository.save(event), getViews(eventId));
    }

    public List<EventShortDto> getPublicEvents(String text, List<Long> categories, Boolean paid,
                                               LocalDateTime rangeStart, LocalDateTime rangeEnd,
                                               boolean onlyAvailable, String sort, int from, int size,
                                               HttpServletRequest request) {
        if (rangeStart != null && rangeEnd != null && rangeStart.isAfter(rangeEnd)) {
            throw new BadRequestException("rangeStart must be before rangeEnd");
        }
        LocalDateTime start = rangeStart != null ? rangeStart : LocalDateTime.now();
        boolean sortByViews = "VIEWS".equals(sort);
        Pageable page = sortByViews
                ? Pageable.unpaged()
                : new OffsetBasedPageRequest(from, size, Sort.by("eventDate").ascending());

        List<Event> events = eventRepository.findPublicEvents(
                text, categories, paid, start, rangeEnd, onlyAvailable, page);
        sendHit(request);

        Map<Long, Long> viewsByEvent = getViewsForEvents(events);
        List<EventShortDto> result = events.stream()
                .map(e -> EventMapper.toEventShortDto(e, viewsByEvent.getOrDefault(e.getId(), 0L)))
                .collect(Collectors.toList());

        if (sortByViews) {
            result.sort(Comparator.comparing(EventShortDto::getViews).reversed());
            int pageStart = Math.min(from, result.size());
            int pageEnd = (int) Math.min((long) pageStart + size, result.size());
            return new ArrayList<>(result.subList(pageStart, pageEnd));
        }
        return result;
    }

    public EventFullDto getPublicEvent(Long id, HttpServletRequest request) {
        Event event = eventRepository.findByIdAndState(id, EventState.PUBLISHED)
                .orElseThrow(() -> new NotFoundException("Event with id=" + id + " was not found"));
        sendHit(request);
        return EventMapper.toEventFullDto(event, getViews(id));
    }

    private void applyUserUpdate(Event event, UpdateEventUserRequest dto) {
        if (dto.getAnnotation() != null) event.setAnnotation(dto.getAnnotation());
        if (dto.getCategory() != null) event.setCategory(categoryService.getCategoryOrThrow(dto.getCategory()));
        if (dto.getDescription() != null) event.setDescription(dto.getDescription());
        if (dto.getEventDate() != null) {
            if (dto.getEventDate().isBefore(LocalDateTime.now().plusHours(2))) {
                throw new BadRequestException("Event date must be at least 2 hours from now");
            }
            event.setEventDate(dto.getEventDate());
        }
        if (dto.getLocation() != null) {
            event.setLocation(new Location(dto.getLocation().getLat(), dto.getLocation().getLon()));
        }
        if (dto.getPaid() != null) event.setPaid(dto.getPaid());
        if (dto.getParticipantLimit() != null) event.setParticipantLimit(dto.getParticipantLimit());
        if (dto.getRequestModeration() != null) event.setRequestModeration(dto.getRequestModeration());
        if (dto.getTitle() != null) event.setTitle(dto.getTitle());
    }

    private void applyAdminUpdate(Event event, UpdateEventAdminRequest dto) {
        if (dto.getAnnotation() != null) event.setAnnotation(dto.getAnnotation());
        if (dto.getCategory() != null) event.setCategory(categoryService.getCategoryOrThrow(dto.getCategory()));
        if (dto.getDescription() != null) event.setDescription(dto.getDescription());
        if (dto.getEventDate() != null) {
            if (dto.getEventDate().isBefore(LocalDateTime.now().plusHours(1))) {
                throw new BadRequestException("Event date must be at least 1 hour from now");
            }
            event.setEventDate(dto.getEventDate());
        }
        if (dto.getLocation() != null) {
            event.setLocation(new Location(dto.getLocation().getLat(), dto.getLocation().getLon()));
        }
        if (dto.getPaid() != null) event.setPaid(dto.getPaid());
        if (dto.getParticipantLimit() != null) event.setParticipantLimit(dto.getParticipantLimit());
        if (dto.getRequestModeration() != null) event.setRequestModeration(dto.getRequestModeration());
        if (dto.getTitle() != null) event.setTitle(dto.getTitle());
    }

    public Map<Long, Long> getViewsForEvents(List<Event> events) {
        if (events == null || events.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            List<String> uris = events.stream()
                    .map(event -> "/events/" + event.getId())
                    .collect(Collectors.toList());
            LocalDateTime start = STATS_START;
            LocalDateTime end = LocalDateTime.now().plusMinutes(1);
            ResponseEntity<Object> response = statsClient.getStats(start, end, uris, true);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() instanceof List<?> list) {
                Map<String, Long> viewsByUri = new HashMap<>();
                for (Object item : list) {
                    if (item instanceof Map<?, ?> stat
                            && stat.get("uri") != null
                            && stat.get("hits") instanceof Number hits) {
                        viewsByUri.put(stat.get("uri").toString(), hits.longValue());
                    }
                }
                Map<Long, Long> result = new HashMap<>();
                for (Event event : events) {
                    result.put(event.getId(), viewsByUri.getOrDefault("/events/" + event.getId(), 0L));
                }
                return result;
            }
        } catch (Exception ignored) {
        }
        Map<Long, Long> empty = new HashMap<>();
        for (Event event : events) {
            empty.put(event.getId(), 0L);
        }
        return empty;
    }

    private void sendHit(HttpServletRequest request) {
        try {
            EndpointHitDto hit = EndpointHitDto.builder()
                    .app("ewm-main-service")
                    .uri(request.getRequestURI())
                    .ip(request.getRemoteAddr())
                    .timestamp(LocalDateTime.now())
                    .build();
            statsClient.saveHit(hit);
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private Long getViews(Long eventId) {
        try {
            LocalDateTime start = STATS_START;
            LocalDateTime end = LocalDateTime.now().plusMinutes(1);
            ResponseEntity<Object> response = statsClient.getStats(start, end,
                    List.of("/events/" + eventId), true);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() instanceof List<?> list) {
                List<Map<String, Object>> stats = (List<Map<String, Object>>) list;
                if (!stats.isEmpty() && stats.get(0).get("hits") != null) {
                    return ((Number) stats.get(0).get("hits")).longValue();
                }
            }
        } catch (Exception ignored) {
        }
        return 0L;
    }

    public Event getEventOrThrow(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new NotFoundException("Event with id=" + eventId + " was not found"));
    }
}
