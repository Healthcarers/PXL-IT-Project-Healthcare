package be.pxl.healthcareapi.authentication.services;

import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.dto.PersonIdRequest;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.authentication.repository.PersonRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class PersonService implements PersonLookup {
    private final PersonRepository personRepo;

    public PersonService(PersonRepository personRepo){
        this.personRepo = personRepo;
    }

    @Override
    public Person getPersonByUUID(PersonIdRequest request){
        UUID uuid = UUID.fromString(request.uuid());
        Optional<Person> personOptional = personRepo.findById(uuid);

        if (personOptional.isEmpty()){
            throw new NotFoundException("Deze gebruiker kon niet gevonden worden");
        }

        return personOptional.get();
    }

    @Override
    public Person getPersonByUUID(UUID uuid){
        Optional<Person> personOptional = personRepo.findById(uuid);

        if (personOptional.isEmpty()){
            throw new NotFoundException("Deze gebruiker kon niet gevonden worden");
        }

        return personOptional.get();
    }

}

