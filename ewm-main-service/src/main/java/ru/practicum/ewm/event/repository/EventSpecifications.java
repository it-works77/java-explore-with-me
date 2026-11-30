package ru.practicum.ewm.event.repository;

import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import ru.practicum.ewm.event.dto.QueryEventAdminRequestDto;
import ru.practicum.ewm.event.dto.QueryEventPublicRequestDto;
import ru.practicum.ewm.event.model.Event;
import ru.practicum.ewm.event.model.EventState;
import ru.practicum.ewm.request.model.Request;
import ru.practicum.ewm.request.model.RequestStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class EventSpecifications {
    private static final char LIKE_ESCAPE = '\\';

    /**
     * Подгружает category и initiator одним запросом (против N+1).
     * Пропускается для count-запроса (Spring Data JPA может вызывать count(spec)).
     */
    public static Specification<Event> fetchCategoryAndInitiator() {
        return (root, query, cb) -> {
            assert query != null;
            if (Long.class != query.getResultType()) {
                root.fetch("category", JoinType.LEFT);
                root.fetch("initiator", JoinType.LEFT);
            }
            return cb.conjunction();
        };
    }

    // ===== Общие фильтры (используются и админом, и пользователем) =====

    public static Specification<Event> byCategories(List<Long> categories) {
        return (root, query, cb) ->
                (categories == null || categories.isEmpty())
                        ? cb.conjunction()
                        : root.get("category").get("id").in(categories);
    }

    public static Specification<Event> byRangeStart(LocalDateTime rangeStart) {
        return (root, query, cb) ->
                (rangeStart == null)
                        ? cb.conjunction()
                        : cb.greaterThanOrEqualTo(root.get("eventDate"), rangeStart);
    }

    public static Specification<Event> byRangeEnd(LocalDateTime rangeEnd) {
        return (root, query, cb) ->
                (rangeEnd == null)
                        ? cb.conjunction()
                        : cb.lessThanOrEqualTo(root.get("eventDate"), rangeEnd);
    }

    // ===== Только для админа =====

    public static Specification<Event> byInitiators(List<Long> users) {
        return (root, query, cb) ->
                (users == null || users.isEmpty())
                        ? cb.conjunction()
                        : root.get("initiator").get("id").in(users);
    }

    public static Specification<Event> byStates(List<EventState> states) {
        return (root, query, cb) ->
                (states == null || states.isEmpty())
                        ? cb.conjunction()
                        : root.get("state").in(states);
    }

    public static Specification<Event> byState(EventState state) {
        return (root, query, cb) -> cb.equal(root.get("state"), state);
    }

    // ===== Только для пользователя =====

    public static Specification<Event> byText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return cb.conjunction();
            }
            String pattern = "%" + escapeLike(text.toLowerCase(Locale.ROOT)) + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("annotation")), pattern, LIKE_ESCAPE),
                    cb.like(cb.lower(root.get("description")), pattern, LIKE_ESCAPE)
            );
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public static Specification<Event> byPaid(Boolean paid) {
        return (root, query, cb) ->
                (paid == null)
                        ? cb.conjunction()
                        : cb.equal(root.get("paid"), paid);
    }

    /**
     * onlyAvailable = true → только события, где confirmedRequests < participantLimit
     * (или participantLimit == 0, что означает «без ограничения»)
     */
    public static Specification<Event> byOnlyAvailable(Boolean onlyAvailable) {
        return (root, query, cb) -> {
            if (onlyAvailable == null || !onlyAvailable) {
                return cb.conjunction();
            }
            assert query != null;
            Subquery<Long> confirmedSubquery = query.subquery(Long.class);
            Root<Request> request = confirmedSubquery.from(Request.class);
            confirmedSubquery.select(cb.count(request))
                    .where(cb.equal(request.get("event"), root),
                            cb.equal(request.get("status"), RequestStatus.CONFIRMED));

            return cb.or(
                    cb.equal(root.get("participantLimit"), 0),
                    cb.lessThan(confirmedSubquery, root.get("participantLimit").as(Long.class))
            );
        };
    }

    // ===== Сборка для админа =====

    /**
     * Собирает все фильтры в одну спецификацию.
     * Пустые/отсутствующие фильтры дают cb.conjunction() — «WHERE 1=1», не влияет на запрос.
     */
    public static Specification<Event> combineForAdmin(QueryEventAdminRequestDto dto) {
        return Specification.where(fetchCategoryAndInitiator())
                .and(byInitiators(dto.getUsers()))
                .and(byStates(dto.getStates()))
                .and(byCategories(dto.getCategories()))
                .and(byRangeStart(dto.getRangeStart()))
                .and(byRangeEnd(dto.getRangeEnd()));
    }

    // ===== Сборка для пользователя =====

    /**
     * Собирает все фильтры в одну спецификацию.
     * Пустые/отсутствующие фильтры дают cb.conjunction() — «WHERE 1=1», не влияет на запрос.
     */
    public static Specification<Event> combineForUser(QueryEventPublicRequestDto dto) {
        return Specification.where(fetchCategoryAndInitiator())
                .and(byText(dto.getText()))
                .and(byCategories(dto.getCategories()))
                .and(byPaid(dto.getPaid()))
                .and(byRangeStart(dto.getRangeStart()))
                .and(byRangeEnd(dto.getRangeEnd()))
                .and(byOnlyAvailable(dto.getOnlyAvailable()));
    }
}
