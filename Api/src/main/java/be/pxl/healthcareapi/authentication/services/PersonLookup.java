package be.pxl.healthcareapi.authentication.services;

import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.dto.PersonIdRequest;

import java.util.UUID;

public interface PersonLookup {
    Person getPersonByUUID(PersonIdRequest request);

    Person getPersonByUUID(UUID uuid);
}
