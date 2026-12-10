package be.pxl.healthcareapi.authentication.repository;

import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.domein.AccessToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AccessTokenRepository extends JpaRepository<AccessToken, UUID> {
    Optional<AccessToken> findByJwtId(String jwtId);

    void deleteAllByPerson(Person person);

    Person person(Person person);
}
