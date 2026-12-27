package com.tomato.live.controller;

import com.tomato.live.exception.ApiException;
import com.tomato.live.security.Access;
import com.tomato.live.service.DispatchService;
import com.tomato.live.service.RiderLocationService;
import com.tomato.live.service.TrackingService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/riders")
public class RiderController {

    private final RiderLocationService locationService;
    private final DispatchService dispatchService;
    private final TrackingService trackingService;

    public RiderController(RiderLocationService locationService, DispatchService dispatchService,
                           TrackingService trackingService) {
        this.locationService = locationService;
        this.dispatchService = dispatchService;
        this.trackingService = trackingService;
    }

    @PostMapping("/{id}/location")
    public Map<String, Object> updateLocation(@PathVariable("id") String id,
                                              @RequestBody Map<String, Object> body,
                                              Authentication auth) {
        Access.require(auth.getName().equals(id));
        if (!(body.get("lat") instanceof Number lat) || !(body.get("lng") instanceof Number lng)
                || Math.abs(lat.doubleValue()) > 85 || Math.abs(lng.doubleValue()) > 180) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Valid lat and lng required");
        }
        locationService.updateLocation(id, lat.doubleValue(), lng.doubleValue());
        trackingService.onRiderLocation(id, lat.doubleValue(), lng.doubleValue());
        return Map.of("ok", true);
    }

    @GetMapping("/{id}/offers")
    public Map<String, Object> offers(@PathVariable("id") String id, Authentication auth) {
        Access.require(auth.getName().equals(id));
        return Map.of("offers", dispatchService.pendingFor(id));
    }

    @PostMapping("/{id}/offers/{offerId}/accept")
    public Map<String, Object> accept(@PathVariable("id") String id,
                                      @PathVariable("offerId") String offerId,
                                      Authentication auth) {
        Access.require(auth.getName().equals(id));
        if (!dispatchService.acceptOffer(id, offerId)) {
            throw new ApiException(HttpStatus.CONFLICT, "OFFER_UNAVAILABLE",
                    "Offer expired, taken or over capacity");
        }
        return Map.of("accepted", true);
    }
}
