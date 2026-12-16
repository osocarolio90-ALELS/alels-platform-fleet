package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRepository;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.engine.CorrelationEngine;
@Service
public class AnalyticsService {
 private final TelemetryDeviceRepository devices;
 private final AnalyticsRepository repository;
 public AnalyticsService(TelemetryDeviceRepository devices,AnalyticsRepository repository){this.devices=devices;this.repository=repository;}
 public record Result(List<AnalyticsRepository.Point> points, int validCount, int missingCount, Double minimum, Double maximum, Double median, String conclusion){}
 public record Relationship(int pairedCount, Double pearson, String conclusion){}
 @Transactional(readOnly=true, timeout=10)
 public AnalyticsRepository.Coverage coverage(JwtUserContext user, Long id) {
     var device = inventoryDevice(user, id);
     return repository.coverage(device.companyId(), device.imei());
 }

 @Transactional(readOnly=true, timeout=10)
 public List<AnalyticsRepository.Parameter> parameters(JwtUserContext user, Long id, String from, String to) {
     var device = inventoryDevice(user, id);
     try {
         Instant start = Instant.parse(from), end = Instant.parse(to);
         if (!end.isAfter(start)) throw new DateTimeException("Invalid interval");
         return repository.parameters(device.companyId(), device.imei(), start, end);
     } catch (DateTimeException error) {
         throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid analysis period");
     }
 }

 public record LogPage(List<AnalyticsRepository.Point> rows, String nextFrom) {}

 @Transactional(readOnly=true, timeout=10)
 public LogPage parameterLog(JwtUserContext user, Long id, String from, String to,
                             String field, String source, String unit) {
     var device = inventoryDevice(user, id);
     try {
         Instant start = Instant.parse(from), end = Instant.parse(to);
         if (!end.isAfter(start) || field.isBlank() || field.length() > 120 || source.length() > 80 || unit.length() > 80) {
             throw new DateTimeException("Invalid log filter");
         }
         var rows = repository.historyPage(device.companyId(), device.imei(), start, end, field, source, unit, 51);
         return rows.size() > 50 ? new LogPage(rows.subList(0, 50), rows.get(50).time()) : new LogPage(rows, null);
     } catch (DateTimeException error) {
         throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid log filter");
     }
 }

 private TelemetryDeviceRepository.DeviceAccess inventoryDevice(JwtUserContext user, Long id) {
     return devices.accessById(id, user.companyId(), user.normalizedRole())
         .filter(device -> device.companyId() != null && device.companyId() > 0)
         .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
 }
 @Transactional(readOnly=true, timeout=15)
 public Relationship relationship(JwtUserContext user,Long id,String from,String to,
                                  String fieldA,String sourceA,String unitA,String fieldB,String sourceB,String unitB,
                                  int toleranceSeconds){
 if(toleranceSeconds<0||toleranceSeconds>300)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid alignment tolerance");
 if(Objects.equals(fieldA,fieldB)&&Objects.equals(sourceA,sourceB)&&Objects.equals(unitA,unitB))
     throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Select distinct parameters");
 var first=history(user,id,from,to,fieldA,sourceA,unitA);
 var second=history(user,id,from,to,fieldB,sourceB,unitB);
 var paired=new CorrelationEngine().pearson(
     first.points().stream().map(p->new CorrelationEngine.Sample(Instant.parse(p.time()),p.value())).toList(),
     second.points().stream().map(p->new CorrelationEngine.Sample(Instant.parse(p.time()),p.value())).toList(),
     Duration.ofSeconds(toleranceSeconds));
 return new Relationship(paired.pairedCount(),paired.coefficient(),
     "Timestamp-aligned Pearson correlation is descriptive and does not establish a cause. Missing or conflicting values are excluded.");
 }
 @Transactional(readOnly=true)
 public List<AnalyticsRepository.Event> events(JwtUserContext user,Long id,String from,String to){
 var device=devices.accessById(id,user.companyId(),user.normalizedRole()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
 if(device.companyId()==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND);
 Instant start,end;
 try{start=Instant.parse(from);end=Instant.parse(to);}catch(DateTimeException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid timestamps");}
 if(!end.isAfter(start))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid analysis period");
 return repository.events(device.companyId(),device.id(),device.imei(),start,end);
 }
 @Transactional(readOnly=true, timeout=10)
 public Result history(JwtUserContext user,Long id,String from,String to,String field,String source,String unit){
 var device=devices.accessById(id,user.companyId(),user.normalizedRole()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
 if(device.companyId()==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
 Instant start,end;
 try{start=Instant.parse(from);end=Instant.parse(to);}catch(DateTimeException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid timestamps");}
 if(!end.isAfter(start)||field.isBlank()||field.length()>120||source.length()>80||unit.length()>80)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid analysis selection");
 var points=repository.history(device.companyId(),device.imei(),start,end,field,source,unit);
 if(points.size()>10000)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Select a shorter interval");
 var values=points.stream().map(AnalyticsRepository.Point::value).filter(Objects::nonNull).filter(Double::isFinite).sorted().toList();
 int count=values.size();
 Double median=count==0?null:count%2==1?values.get(count/2):values.get(count/2-1)/2+values.get(count/2)/2;
 return new Result(points,count,points.size()-count,count==0?null:values.get(0),count==0?null:values.get(count-1),median,"Descriptive analysis only. Operating context and verified diagnostic evidence are required before identifying a cause.");
 }
}
