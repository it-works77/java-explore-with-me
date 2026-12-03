package ru.practicum.ewm.request.repository;

public interface RequestCountProjection {
    Long getEventId();

    Long getCount();
}
