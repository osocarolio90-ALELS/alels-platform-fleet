package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.controller;
import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service.AnalyticsService;
@RestController
@RequestMapping("/api/telemetry/devices/{deviceId}/workspace/analytics")
public class AnalyticsController {
 private final AnalyticsService service;
 public AnalyticsController(AnalyticsService service){this.service=service;}
 @GetMapping("/parameter-log")
 public AnalyticsService.LogPage parameterLog(Authentication auth, @PathVariable Long deviceId,
         @RequestParam String from, @RequestParam String to, @RequestParam String field,
         @RequestParam(defaultValue="") String source, @RequestParam(defaultValue="") String unit) {
     return service.parameterLog((JwtUserContext) auth.getPrincipal(), deviceId, from, to, field, source, unit);
 }
 @GetMapping("/coverage")
 public com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRepository.Coverage coverage(
         Authentication auth, @PathVariable Long deviceId) {
     return service.coverage((JwtUserContext) auth.getPrincipal(), deviceId);
 }
 @GetMapping("/parameters")
 public List<com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRepository.Parameter> parameters(
         Authentication auth, @PathVariable Long deviceId, @RequestParam String from, @RequestParam String to) {
     return service.parameters((JwtUserContext) auth.getPrincipal(), deviceId, from, to);
 }
 @GetMapping("/relationship")
 public AnalyticsService.Relationship relationship(Authentication auth,@PathVariable Long deviceId,
 @RequestParam String from,@RequestParam String to,@RequestParam String fieldA,
 @RequestParam(defaultValue="") String sourceA,@RequestParam(defaultValue="") String unitA,
 @RequestParam String fieldB,@RequestParam(defaultValue="") String sourceB,
 @RequestParam(defaultValue="") String unitB,@RequestParam(defaultValue="30") int toleranceSeconds){
 return service.relationship((JwtUserContext)auth.getPrincipal(),deviceId,from,to,fieldA,sourceA,unitA,
 fieldB,sourceB,unitB,toleranceSeconds);
 }
 @GetMapping("/events")
 public List<com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRepository.Event> events(
 Authentication auth,@PathVariable Long deviceId,@RequestParam String from,@RequestParam String to){
 return service.events((JwtUserContext)auth.getPrincipal(),deviceId,from,to);
 }
 @GetMapping("/history")
 public AnalyticsService.Result history(Authentication auth,@PathVariable Long deviceId,@RequestParam String from,@RequestParam String to,@RequestParam String field,@RequestParam(defaultValue="") String source,@RequestParam(defaultValue="") String unit){
 return service.history((JwtUserContext)auth.getPrincipal(),deviceId,from,to,field,source,unit);
 }
}
