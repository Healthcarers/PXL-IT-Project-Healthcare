package be.pxl.healthcareapi.authentication.services;

import be.pxl.healthcareapi.authentication.dto.AuthResponse;
import be.pxl.healthcareapi.authentication.dto.LoginRequest;
import be.pxl.healthcareapi.authentication.dto.RegisterRequest;
import be.pxl.healthcareapi.authentication.dto.RegisterResponse;
import be.pxl.healthcareapi.authentication.domein.Person;
import be.pxl.healthcareapi.authentication.domein.RefreshToken;
import be.pxl.healthcareapi.authentication.domein.TokenPair;
import be.pxl.healthcareapi.authentication.domein.Role;
import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.authentication.repository.PersonRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final PersonRepository personRepo;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokenService;
    private final JwtDecoder jwtDecoder;

    public RegisterResponse registerUser(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (personRepo.existsByEmailIgnoreCase(email)) {
            throw new DataIntegrityViolationException("Email is already registered");
        }

        String hashedPassword = passwordEncoder.encode(request.password());

        Person user = new Person(request.firstname(), request.lastname(), email, hashedPassword);
        user.setRole(Role.CURSIST);

        personRepo.save(user);

        return new RegisterResponse("Account voor " + user.getFirstname() + " " + user.getLastname() + " is registreerd.");
    }

    public TokenPair login(LoginRequest loginRequest) {
        Optional<Person> personOptional = personRepo.getPersonByEmailIgnoreCase(normalizeEmail(loginRequest.email()));
        if (personOptional.isEmpty()) {
            throw new BadRequestException("Login gegevens zijn niet correct");
        }

        Person person = personOptional.get();
        if (!passwordEncoder.matches(loginRequest.password(), person.getPassword())) {
            throw new BadRequestException("Login gegevens zijn niet correct");
        }

        String accesToken = jwtService.generateToken(person.getId(), person.getRole());
        String refreshToken = refreshTokenService.createRefreshToken(person);

        return new TokenPair(accesToken, refreshToken);
    }

    public void logout (String accessToken, String refreshTokenString){
        Jwt jwt = jwtDecoder.decode(accessToken);
        accessTokenService.revoke(jwt.getId());
        RefreshToken refreshToken = refreshTokenService.validateRefreshToken(refreshTokenString);
        refreshTokenService.revokeToken(refreshToken);
    }

    @Transactional
    public TokenPair refresh(String rawRefreshToken) {

        RefreshToken oldToken =
                refreshTokenService.validateRefreshToken(rawRefreshToken);

        Person person = oldToken.getPerson();

        refreshTokenService.revokeToken(oldToken);

        String newAccessToken =
                jwtService.generateToken(person.getId(), person.getRole());

        String newRefreshToken =
                refreshTokenService.createRefreshToken(person);

        return new TokenPair(newAccessToken, newRefreshToken);
    }

    public AuthResponse getPersonFromUUID(String token){
        UUID uuid = jwtService.extractUserId(token);
        Optional<Person> personOptional = personRepo.getPersonById(uuid);
        if (personOptional.isEmpty()){
            throw new BadRequestException("Deze persoon bestaat niet");
        }
        Person person = personOptional.get();

        return new AuthResponse(
                person.getId(),
                person.getFirstname(),
                person.getLastname(),
                person.getRole()
        );
    }

    private static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
