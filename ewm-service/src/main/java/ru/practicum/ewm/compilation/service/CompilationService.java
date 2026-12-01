package ru.practicum.ewm.compilation.service;

import lombok.RequiredArgsConstructor;
import ru.practicum.ewm.util.OffsetBasedPageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.practicum.ewm.compilation.dto.CompilationDto;
import ru.practicum.ewm.compilation.dto.NewCompilationDto;
import ru.practicum.ewm.compilation.dto.UpdateCompilationRequest;
import ru.practicum.ewm.compilation.model.Compilation;
import ru.practicum.ewm.compilation.repository.CompilationRepository;
import ru.practicum.ewm.event.dto.EventShortDto;
import ru.practicum.ewm.event.mapper.EventMapper;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.repository.EventRepository;
import ru.practicum.ewm.event.service.EventService;
import ru.practicum.ewm.exception.NotFoundException;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompilationService {
    private final CompilationRepository compilationRepository;
    private final EventRepository eventRepository;
    private final EventService eventService;

    @Transactional
    public CompilationDto create(NewCompilationDto dto) {
        Set<Event> events = resolveEvents(dto.getEvents());
        Compilation compilation = Compilation.builder()
                .title(dto.getTitle())
                .pinned(dto.getPinned() != null && dto.getPinned())
                .events(events)
                .build();
        return toDto(compilationRepository.save(compilation));
    }

    @Transactional
    public void delete(Long compId) {
        if (!compilationRepository.existsById(compId)) {
            throw new NotFoundException("Compilation with id=" + compId + " was not found");
        }
        compilationRepository.deleteById(compId);
    }

    @Transactional
    public CompilationDto update(Long compId, UpdateCompilationRequest dto) {
        Compilation compilation = compilationRepository.findById(compId)
                .orElseThrow(() -> new NotFoundException("Compilation with id=" + compId + " was not found"));
        if (dto.getTitle() != null) compilation.setTitle(dto.getTitle());
        if (dto.getPinned() != null) compilation.setPinned(dto.getPinned());
        if (dto.getEvents() != null) compilation.setEvents(resolveEvents(dto.getEvents()));
        return toDto(compilationRepository.save(compilation));
    }

    public List<CompilationDto> getAll(Boolean pinned, int from, int size) {
        List<Compilation> list = pinned != null
                ? compilationRepository.findByPinned(pinned, new OffsetBasedPageRequest(from, size))
                : compilationRepository.findAll(new OffsetBasedPageRequest(from, size)).getContent();
        return list.stream().map(this::toDto).collect(Collectors.toList());
    }

    public CompilationDto getById(Long compId) {
        return toDto(compilationRepository.findById(compId)
                .orElseThrow(() -> new NotFoundException("Compilation with id=" + compId + " was not found")));
    }

    private Set<Event> resolveEvents(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) return new HashSet<>();
        return new HashSet<>(eventRepository.findByIdIn(new java.util.ArrayList<>(ids)));
    }

    private CompilationDto toDto(Compilation c) {
        List<Event> sourceEvents = c.getEvents() == null
                ? Collections.emptyList() : new java.util.ArrayList<>(c.getEvents());
        java.util.Map<Long, Long> views = eventService.getViewsForEvents(sourceEvents);
        List<EventShortDto> events = sourceEvents.stream()
                .map(e -> EventMapper.toEventShortDto(e, views.getOrDefault(e.getId(), 0L)))
                .collect(Collectors.toList());
        return CompilationDto.builder()
                .id(c.getId())
                .title(c.getTitle())
                .pinned(c.getPinned())
                .events(events)
                .build();
    }
}
