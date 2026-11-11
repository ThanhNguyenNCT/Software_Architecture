package vn.edu.hcmut.tmc.identity;

import java.util.List;

public record MeResponse(long employeeId, String employeeCode, String fullName, List<String> roles) {
}
