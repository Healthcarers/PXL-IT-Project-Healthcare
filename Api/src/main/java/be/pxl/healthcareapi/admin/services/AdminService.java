package be.pxl.healthcareapi.admin.services;

import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.domein.Role;
import be.pxl.healthcareapi.admin.dto.AdminAccountResponse;
import be.pxl.healthcareapi.admin.dto.AdminStatsResponse;
import be.pxl.healthcareapi.authentication.dto.PersonIdRequest;
import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.authentication.repository.AccessTokenRepository;
import be.pxl.healthcareapi.authentication.repository.PersonRepository;
import be.pxl.healthcareapi.authentication.repository.RefreshTokenRepository;
import be.pxl.healthcareapi.authentication.services.PersonLookup;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@RequiredArgsConstructor
@Service
public class AdminService {
    private final PersonRepository personRepo;
    private final RefreshTokenRepository refreshTokenRepo;
    private final PersonLookup personService;
    private final AccessTokenRepository accessTokenRepository;

    @PreAuthorize("hasRole('ADMIN')")
    public AdminStatsResponse getStats() {
        long totalAccounts = personRepo.count();
        long lectoren = personRepo.countByRole(Role.LECTOR);
        long cursisten = personRepo.countByRole(Role.CURSIST);

        return new AdminStatsResponse(totalAccounts, lectoren, cursisten);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public List<AdminAccountResponse> getAccounts() {
        return getAccounts(null, null);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public List<AdminAccountResponse> getAccounts(String search, Role role) {
        String normalizedSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return personRepo.findAll().stream()
                .filter(person -> person.getRole() != Role.ADMIN)
                .filter(person -> role == null || person.getRole() == role)
                .filter(person -> matchesSearch(person, normalizedSearch))
                .map(person -> new AdminAccountResponse(
                        person.getId(),
                        person.getFirstname(),
                        person.getLastname(),
                        person.getEmail(),
                        person.getRole(),
                        person.getCreatedAt()
                ))
                .toList();
    }

    private static boolean matchesSearch(Person person, String normalizedSearch) {
        if (normalizedSearch.isEmpty()) {
            return true;
        }
        String first = person.getFirstname() == null ? "" : person.getFirstname().toLowerCase(Locale.ROOT);
        String last = person.getLastname() == null ? "" : person.getLastname().toLowerCase(Locale.ROOT);
        String fullName = (first + " " + last).trim();
        String email = person.getEmail() == null ? "" : person.getEmail().toLowerCase(Locale.ROOT);
        return first.contains(normalizedSearch)
                || last.contains(normalizedSearch)
                || fullName.contains(normalizedSearch)
                || email.contains(normalizedSearch);
    }

    //TODO moet in securityFilterChain gedaan worden
    @PreAuthorize("hasRole('ADMIN')")
    public void setPersonRole(PersonIdRequest personIdRequest){
        Person personToChange = personService.getPersonByUUID(personIdRequest);
        if (personToChange.getRole() == Role.ADMIN){
            throw new BadRequestException("Admin role kan niet veranderd worden");
        }
        else if (personToChange.getRole() == Role.CURSIST){
            personToChange.changeRole(Role.LECTOR);
        }
        else {
            personToChange.changeRole(Role.CURSIST);
        }
        personRepo.save(personToChange);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void deletePerson(PersonIdRequest personIdRequest) {
        Person personToDelete = personService.getPersonByUUID(personIdRequest);

        if (personToDelete.getRole() == Role.ADMIN) {
            throw new BadRequestException("Deze gebruiker kan je niet verwijderen");
        }

        refreshTokenRepo.deleteAllByPerson(personToDelete);
        accessTokenRepository.deleteAllByPerson(personToDelete);
        personRepo.delete(personToDelete);
    }
}
