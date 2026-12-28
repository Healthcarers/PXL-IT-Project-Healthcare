package be.pxl.healthcareapi.authentication.repository;

import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.domein.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PersonRepository extends JpaRepository<Person, UUID> {
    Optional<Person> getPersonByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<Person> getPersonById(UUID id);

    long countByRole(Role role);
}
