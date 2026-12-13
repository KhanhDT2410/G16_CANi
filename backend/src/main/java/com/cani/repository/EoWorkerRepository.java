package com.cani.repository;

import com.cani.entity.EoWorker;
import com.cani.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EoWorkerRepository extends JpaRepository<EoWorker, UUID> {

    Optional<EoWorker> findByEventOrganizer_EoIdAndWorker_WorkerId(UUID eoId, UUID workerId);

    boolean existsByEventOrganizer_EoIdAndWorker_WorkerId(UUID eoId, UUID workerId);

    @Query("SELECT ew FROM EoWorker ew " +
           "JOIN FETCH ew.worker w " +
           "JOIN FETCH w.user u " +
           "WHERE ew.eventOrganizer.eoId = :eoId " +
           "ORDER BY ew.isFavorited DESC, ew.createdAt DESC")
    List<EoWorker> findByEventOrganizer_EoId(@Param("eoId") UUID eoId);

    @Query("SELECT ew FROM EoWorker ew " +
           "JOIN FETCH ew.worker w " +
           "JOIN FETCH w.user u " +
           "WHERE ew.eventOrganizer.eoId = :eoId " +
           "AND (ew.isBlacklisted IS NULL OR ew.isBlacklisted = false) " +
           "ORDER BY ew.isFavorited DESC, ew.createdAt DESC")
    List<EoWorker> findActiveTeamByEoId(@Param("eoId") UUID eoId);

    static String normalizeAltPhone(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        String digits = rawQuery.replaceAll("[^0-9]", "");
        if (digits.length() < 8) {
            return null;
        }
        if (digits.startsWith("84")) {
            return "0" + digits.substring(2);
        }
        if (digits.startsWith("0")) {
            return "84" + digits.substring(1);
        }
        return digits;
    }

    static boolean matchesPhoneQuery(String storedPhone, String normalizedQuery, String altPhone) {
        if (storedPhone == null || storedPhone.isBlank() || normalizedQuery == null) {
            return false;
        }
        String lowerPhone = storedPhone.toLowerCase();
        if (lowerPhone.contains(normalizedQuery)) {
            return true;
        }
        String queryDigits = normalizedQuery.replaceAll("[^0-9]", "");
        if (queryDigits.length() >= 8) {
            String phoneDigits = lowerPhone.replaceAll("[^0-9]", "");
            if (phoneDigits.contains(queryDigits)) {
                return true;
            }
            if (altPhone != null && phoneDigits.contains(altPhone)) {
                return true;
            }
        }
        return altPhone != null && lowerPhone.contains(altPhone);
    }

    default List<EoWorker> findMyTeamMembers(UUID eoId, String search, Boolean favoritedOnly) {
        List<EoWorker> all = findActiveTeamByEoId(eoId);
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        boolean onlyFav = Boolean.TRUE.equals(favoritedOnly);
        String q = (search != null && !search.isBlank()) ? search.trim().toLowerCase() : null;
        final String alt = normalizeAltPhone(q);

        return all.stream()
                .filter(ew -> !onlyFav || Boolean.TRUE.equals(ew.getIsFavorited()))
                .filter(ew -> {
                    if (q == null) {
                        return true;
                    }
                    User u = ew.getWorker() != null ? ew.getWorker().getUser() : null;
                    String name = (ew.getWorker() != null && ew.getWorker().getFullName() != null)
                            ? ew.getWorker().getFullName().toLowerCase()
                            : "";
                    String phone = (u != null && u.getPhone() != null) ? u.getPhone() : "";
                    String email = (u != null && u.getEmail() != null)
                            ? u.getEmail().toLowerCase()
                            : "";
                    return name.contains(q)
                            || email.contains(q)
                            || matchesPhoneQuery(phone, q, alt);
                })
                .toList();
    }
}
