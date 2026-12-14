package bt.conference.controller;

import bt.conference.dto.OrganizationRequest;
import bt.conference.dto.OrganizationResponse;
import bt.conference.dto.PagedResponse;
import bt.conference.service.OrganizationService;
import com.fierhub.model.BaseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/organizations")
@RequiredArgsConstructor
public class OrganizationController {

    private final OrganizationService organizationService;

    /**
     * Create / onboard a new organization (with admin user, subscription, policies, and ID policy).
     * POST /api/organizations
     */
    @PostMapping({"", "/", "/create", "/onboard"})
    public BaseResponse createOrganization(@RequestBody OrganizationRequest request) throws Exception {
        OrganizationResponse created = organizationService.createOrganization(request);
        return BaseResponse.Ok(created);
    }

    /**
     * List all non-deleted organizations with pagination and optional status/search filters.
     * GET /api/organizations?pageNumber=1&pageSize=10&status=ACTIVE&searchTerm=bot
     */
    @GetMapping({"", "/"})
    public BaseResponse getAllOrganizations(
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String searchTerm
    ) {
        PagedResponse<OrganizationResponse> response =
                organizationService.getAllOrganizations(pageNumber, pageSize, status, searchTerm);
        return BaseResponse.Ok(response);
    }

    /**
     * Get organization details by numeric ID.
     * GET /api/organizations/{organizationId}
     */
    @GetMapping("/{organizationId}")
    public BaseResponse getOrganizationById(@PathVariable Long organizationId) {
        return BaseResponse.Ok(organizationService.getOrganizationById(organizationId));
    }

    /**
     * Get organization details by organizationCode.
     * GET /api/organizations/code/{organizationCode}
     */
    @GetMapping("/code/{organizationCode}")
    public BaseResponse getOrganizationByCode(@PathVariable String organizationCode) {
        return BaseResponse.Ok(organizationService.getOrganizationByCode(organizationCode));
    }

    /**
     * Update an existing organization.
     * PUT /api/organizations/{organizationId}
     */
    @PutMapping("/{organizationId}")
    public BaseResponse updateOrganization(
            @PathVariable Long organizationId,
            @RequestBody OrganizationRequest request
    ) {
        return BaseResponse.Ok(organizationService.updateOrganization(organizationId, request));
    }

    /**
     * Update organization status (PENDING, ACTIVE, SUSPENDED, INACTIVE, DELETED).
     * PATCH /api/organizations/{organizationId}/status?status=ACTIVE
     */
    @PatchMapping("/{organizationId}/status")
    public BaseResponse updateOrganizationStatus(
            @PathVariable Long organizationId,
            @RequestParam String status
    ) {
        return BaseResponse.Ok(organizationService.updateOrganizationStatus(organizationId, status));
    }

    /**
     * Soft-delete an organization.
     * DELETE /api/organizations/{organizationId}
     */
    @DeleteMapping("/{organizationId}")
    public BaseResponse deleteOrganization(@PathVariable Long organizationId) {
        organizationService.deleteOrganization(organizationId);
        return BaseResponse.Ok(Map.of(
                "organizationId", organizationId,
                "status", "DELETED"
        ));
    }
}
