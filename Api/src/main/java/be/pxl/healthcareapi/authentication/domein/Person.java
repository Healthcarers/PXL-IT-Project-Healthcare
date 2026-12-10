package be.pxl.healthcareapi.authentication.domein;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.UUID;

@Entity
@Getter
@Setter
public class Person {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Setter(AccessLevel.NONE)
    private UUID id;

    private String firstname;

    private String lastname;

    @Column(unique = true)
    @Email
    private String email;

    private String password;

    private Role role;

    @Column(updatable = false)
    @Setter(AccessLevel.NONE)
    private LocalDate createdAt = LocalDate.now();

    public Person(String firstname, String lastname, String email, String password) {
        this.firstname = firstname;
        this.lastname = lastname;
        this.email = email;
        this.password = password;
    }

    public Person(){}

    public void changeRole(Role role){
        this.role = role;
    }
}
