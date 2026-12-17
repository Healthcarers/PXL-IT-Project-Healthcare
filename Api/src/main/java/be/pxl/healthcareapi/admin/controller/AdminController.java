package be.pxl.healthcareapi.admin.controller;

import be.pxl.healthcareapi.admin.dto.AdminAccountResponse;
import be.pxl.healthcareapi.admin.dto.AdminStatsResponse;
import be.pxl.healthcareapi.admin.services.AdminService;
import be.pxl.healthcareapi.authentication.domein.Role;
import be.pxl.healthcareapi.authentication.dto.PersonIdRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AdminService adminService;

    public AdminController (AdminService adminService){
        this.adminService = adminService;
    }

    @GetMapping("/stats")
    public ResponseEntity<AdminStatsResponse> getStats() {
        return ResponseEntity.ok(adminService.getStats());
    }

    @GetMapping("/accounts")
    public ResponseEntity<List<AdminAccountResponse>> getAccounts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Role role
    ) {
        return ResponseEntity.ok(adminService.getAccounts(search, role));
    }

    @DeleteMapping("/delete")
    public ResponseEntity<Void> deletePerson(@Valid @RequestBody PersonIdRequest personIdRequest){
        adminService.deletePerson(personIdRequest);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/changeRole")
    public ResponseEntity<Void> changePersonRole(@Valid @RequestBody PersonIdRequest personIdRequest){
        adminService.setPersonRole(personIdRequest);
        return ResponseEntity.ok().build();
    }
}
