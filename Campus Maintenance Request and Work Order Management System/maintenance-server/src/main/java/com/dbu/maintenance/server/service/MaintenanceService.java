package com.dbu.maintenance.server.service;
import com.dbu.maintenance.server.persistence.*;
import com.dbu.maintenance.application.dto.Requests.*;
import com.dbu.maintenance.application.validation.TechnicianSkills;
import com.dbu.maintenance.domain.enums.*;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

@Service @Transactional
public class MaintenanceService {
  private static final int MAX_STORED_IMAGE_DIMENSION=2048;
  private static final long MAX_SOURCE_IMAGE_PIXELS=100_000_000L;
  private static final int MAX_STORED_IMAGE_BYTES=20*1024*1024;
 private final UserRepository users; private final RequestRepository requests; private final HistoryRepository history; private final RequestPhotoRepository photos; private final NotificationRepository notifications; private final AdminActionService adminActions;
 @Autowired public MaintenanceService(UserRepository u,RequestRepository r,HistoryRepository h,RequestPhotoRepository p,NotificationRepository n,AdminActionService a){users=u;requests=r;history=h;photos=p;notifications=n;adminActions=a;}
 public MaintenanceService(UserRepository u,RequestRepository r,HistoryRepository h,RequestPhotoRepository p,NotificationRepository n){this(u,r,h,p,n,null);}
 public UserEntity user(String name){return users.findByUsername(name).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"User not found"));}
 public List<Map<String,Object>> list(String actor){user(actor);return requests.findAllByArchivedFalseOrderByCreatedAtDesc().stream().map(this::view).toList();}
 public Map<String,Object> create(CreateRequest in,String actor){
  UserEntity requester=user(actor);require(requester.role==UserRole.ADMIN||requester.role==UserRole.STUDENT||requester.role==UserRole.STAFF||requester.role==UserRole.TECHNICIAN,"Only signed-in campus users can submit maintenance requests");
  if(in.title()==null||in.title().isBlank()||in.description()==null||in.description().isBlank()||in.category()==null||in.category().isBlank()||in.building()==null||in.building().isBlank())throw bad("Title, description, category and building are required");
  if(in.title().length()>160||in.description().length()>4000)throw bad("Title is limited to 160 characters and description to 4000 characters");
  RequestEntity r=new RequestEntity();r.requester=requester;r.title=in.title().trim();r.description=in.description().trim();r.category=in.category().trim();r.building=in.building().trim();r.room=in.room()==null?"":in.room().trim();r.priority=in.priority()==null?PriorityLevel.NORMAL:in.priority();r.requestNumber="REQ-"+UUID.randomUUID().toString().substring(0,8).toUpperCase();requests.save(r);history.save(new HistoryEntity(r,r.requester,r.status,"Request submitted"));notifyManagers(r,"New maintenance request","A new request is ready for review: "+r.requestNumber+" - "+r.title);if(requester.role==UserRole.ADMIN&&adminActions!=null)adminActions.recordRequest(actor,"Created request "+r.requestNumber,null,r);return view(r);
 }
 public List<Map<String,Object>> duplicates(DuplicateCheck in,String actor){
  UserEntity requester=user(actor);require(requester.role==UserRole.ADMIN||requester.role==UserRole.STUDENT||requester.role==UserRole.STAFF||requester.role==UserRole.TECHNICIAN,"Duplicate checks are available to signed-in campus users");
  if(in==null||in.title()==null||in.category()==null||in.building()==null)return List.of();
  return requests.findAllByArchivedFalseOrderByCreatedAtDesc().stream().filter(r->r.status!=RequestStatus.COMPLETED&&r.status!=RequestStatus.REJECTED)
   .filter(r->r.building.equalsIgnoreCase(in.building().trim())&&r.category.equalsIgnoreCase(in.category().trim()))
   .filter(r->Objects.equals(clean(r.room),clean(in.room())))
   .filter(r->titleSimilarity(r.title,in.title())>=0.5)
   .limit(5).map(r->Map.<String,Object>of("id",r.id,"requestNumber",r.requestNumber,"title",r.title,"building",r.building,"room",r.room==null?"":r.room,"status",r.status.name())).toList();
 }
 public List<Map<String,Object>> uploadPhotos(long id,String actor,List<MultipartFile> files){
  RequestEntity r=req(id);requireOwnerOrAdmin(r,actor);if(files==null||files.isEmpty())return List.of();if(files.size()>4)throw bad("You can attach up to 4 photos");
  List<RequestPhotoEntity> saved=new ArrayList<>();
  for(MultipartFile file:files){if(file.isEmpty())continue;if(file.getSize()>5L*1024*1024)throw bad("Each photo must be 5 MB or smaller");String type=file.getContentType()==null?"":file.getContentType().toLowerCase(Locale.ROOT);if(!Set.of("image/jpeg","image/png","image/gif").contains(type))throw bad("Photos must be JPEG, PNG or GIF images");try{byte[] uploaded=file.getBytes();byte[] normalized=normalizeImage(uploaded);String name=file.getOriginalFilename()==null?"photo.png":file.getOriginalFilename().replace('\\','_').replace('/','_').replace('\r','_').replace('\n','_');saved.add(photos.save(new RequestPhotoEntity(r,name,"image/png",normalized)));}catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Could not read an uploaded photo");}}
  if(!saved.isEmpty())history.save(new HistoryEntity(r,user(actor),r.status,"Uploaded "+saved.size()+" problem photo(s)"));return saved.stream().map(p->Map.<String,Object>of("id",p.id,"fileName",p.fileName,"contentType",p.contentType)).toList();
 }
 public List<Map<String,Object>> photoList(long id,String actor){requireCanRead(req(id),actor);return photos.findByRequestIdOrderByIdAsc(id).stream().map(p->Map.<String,Object>of("id",p.id,"fileName",p.fileName,"contentType",p.contentType)).toList();}
 public RequestPhotoEntity photo(long id,long photoId,String actor){requireCanRead(req(id),actor);RequestPhotoEntity photo=photos.findById(photoId).filter(p->p.request.id.equals(id)).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Photo not found"));try{byte[] normalized=normalizeImage(photo.data);if(!"image/png".equals(photo.contentType)||!Arrays.equals(photo.data,normalized)){photo.data=normalized;photo.contentType="image/png";photo=photos.save(photo);}return photo;}catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Could not read the stored photo. It may be damaged; upload it again.");}}
 public Map<String,Object> reviewDecision(long id,String actor,ReviewDecision d){RequestEntity r=req(id);String before=stateForAdmin(actor,r);require(r.status==RequestStatus.PENDING,"Only pending requests can be reviewed");String action=d.action()==null?"":d.action().trim().toUpperCase(Locale.ROOT);String reason=d.reason()==null?"":d.reason().trim();switch(action){case "APPROVE"->{r.status=RequestStatus.APPROVED;r.reviewNote="";}case "REJECT"->{r.status=RequestStatus.REJECTED;r.rejectionReason=required(reason,"Enter a reason for rejection");r.reviewNote=reason;}case "REQUEST_INFORMATION"->{r.status=RequestStatus.NEEDS_INFORMATION;r.reviewNote=required(reason,"Tell the requester what information is needed");}default->throw bad("Choose approve, reject or request information");}Map<String,Object> result=record(r,actor,action+(reason.isBlank()?"":" : "+reason));recordAdminChange(actor,"Reviewed request "+r.requestNumber,before,r);return result;}
 public Map<String,Object> submitInformation(long id,String actor,AdditionalInformation info){RequestEntity r=req(id);requireOwnerOrAdmin(r,actor);String before=stateForAdmin(actor,r);require(r.status==RequestStatus.NEEDS_INFORMATION,"This request is not waiting for additional information");String text=required(info==null?null:info.text(),"Enter the requested information");r.status=RequestStatus.PENDING;r.reviewNote="";Map<String,Object> result=record(r,actor,"Additional information submitted: "+text);recordAdminChange(actor,"Submitted information for "+r.requestNumber,before,r);return result;}
 public Map<String,Object> get(long id,String actor){RequestEntity r=req(id);requireCanRead(r,actor);return view(r);}
 public Map<String,Object> assign(long id,String actor,Assignment in){
  if(in==null||in.technicianId()==null)throw bad("Select a technician");
  // Acquire the technician lock before reads so simultaneous assignments serialize across server instances.
  UserEntity t=users.findByIdForUpdate(in.technicianId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Technician not found"));
  RequestEntity r=requests.findByIdForUpdate(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Request not found"));
  UserEntity assigningUser=user(actor);
  boolean approveWhileAssigning=r.status==RequestStatus.PENDING&&assigningUser.role==UserRole.ADMIN;
  require(r.status==RequestStatus.APPROVED||r.status==RequestStatus.REOPENED||approveWhileAssigning,"Request must be approved or reopened before assignment; administrators can approve pending requests by assigning them");
  require(t.role==UserRole.TECHNICIAN&&t.active,"Selected user is not an active technician");
  require(availabilityOf(t)==TechnicianAvailability.AVAILABLE&&activeWorkload(t)==0,"Technician is currently busy or unavailable");
  require(hasMatchingSkill(t,r.category),"Technician does not have a skill matching the request category: "+r.category);
  String before=stateForAdmin(actor,r);r.technician=t;r.instructions=in.instructions();if(approveWhileAssigning)r.reviewNote="Approved and assigned by "+assigningUser.username;r.status=RequestStatus.ASSIGNED;t.availability=TechnicianAvailability.BUSY;
  String event=approveWhileAssigning?"Pending request approved and assigned to ":"Assigned to ";
  Map<String,Object> result=record(r,actor,event+t.username);recordAdminChange(actor,event+r.requestNumber+" to "+t.username,before,r);return result;
 }
 public Map<String,Object> progress(long id,String actor,String action,String note){
  RequestEntity r=req(id);UserEntity u=user(actor);require(u.role==UserRole.ADMIN||u.role==UserRole.TECHNICIAN&&Objects.equals(r.technician==null?null:r.technician.id,u.id),"Only the assigned technician or an administrator can update work");String before=u.role==UserRole.ADMIN?stateForAdmin(actor,r):null;String op=action==null?"":action.trim().toUpperCase(Locale.ROOT);
  if(op.equals("REJECT")){require(r.status==RequestStatus.ASSIGNED,"Only a pending assignment can be rejected");String reason=required(note,"Enter a reason for rejecting the assignment");UserEntity previous=r.technician;if(previous!=null){previous.availability=TechnicianAvailability.AVAILABLE;if(!Objects.equals(previous.id,u.id))notifications.save(new NotificationEntity(previous,r,"Assignment declined",u.username+" declined request "+r.requestNumber+": "+reason));}r.technician=null;r.status=RequestStatus.APPROVED;r.instructions="";Map<String,Object> result=record(r,actor,"Assignment rejected: "+reason);recordAdminChange(actor,"Rejected assignment for "+r.requestNumber,before,r);return result;}
  RequestStatus next=switch(op){case "ACCEPT"->RequestStatus.ACCEPTED;case "START"->RequestStatus.IN_PROGRESS;case "HOLD"->RequestStatus.ON_HOLD;case "RESUME"->RequestStatus.IN_PROGRESS;case "SUBMIT"->RequestStatus.PENDING_VERIFICATION;default->throw bad("Action must be ACCEPT, REJECT, START, HOLD, RESUME or SUBMIT");};boolean ok=switch(next){case ACCEPTED->r.status==RequestStatus.ASSIGNED;case IN_PROGRESS->r.status==RequestStatus.ACCEPTED||r.status==RequestStatus.ON_HOLD||r.status==RequestStatus.REOPENED;case ON_HOLD->r.status==RequestStatus.ACCEPTED||r.status==RequestStatus.IN_PROGRESS;case PENDING_VERIFICATION->r.status==RequestStatus.IN_PROGRESS;default->false;};require(ok,"Invalid workflow transition from "+r.status+" to "+next);if(next==RequestStatus.ON_HOLD)required(note,"A reason is required to put work on hold");r.status=next;String message=note==null||note.isBlank()?op:note;Map<String,Object> result=record(r,actor,message);recordAdminChange(actor,"Updated "+r.requestNumber+" to "+next,before,r);return result;
 }
 public Map<String,Object> verify(long id,String actor,Decision d){RequestEntity r=req(id);String before=stateForAdmin(actor,r);require(r.status==RequestStatus.PENDING_VERIFICATION,"Work is not waiting for verification");UserEntity verifier=user(actor);require(!Objects.equals(verifier.id,r.technician==null?null:r.technician.id),"Technician cannot verify their own work");require(verifier.role==UserRole.SUPERVISOR||verifier.role==UserRole.ADMIN,"Supervisor role required");if(!d.approve())required(d.reason(),"A reason is required when returning work");r.status=d.approve()?RequestStatus.COMPLETED:RequestStatus.REOPENED;if(d.approve()&&r.technician!=null)r.technician.availability=TechnicianAvailability.AVAILABLE;Map<String,Object> result=record(r,actor,d.approve()?"Work verified and completed":"Returned for more work: "+d.reason());recordAdminChange(actor,"Verified "+r.requestNumber+(d.approve()?" complete":" returned for repair"),before,r);return result;}
 public List<Map<String,Object>> technicians(){return users.findByRoleAndActiveTrue(UserRole.TECHNICIAN).stream().map(this::technicianView).toList();}
 public List<Map<String,Object>> history(long id,String actor){RequestEntity r=req(id);requireCanRead(r,actor);return history.findByRequestIdOrderByCreatedAtAsc(id).stream().map(h->Map.<String,Object>of("id",h.id,"status",h.status,"actor",h.actor.username,"actorId",h.actor.id,"actorRole",h.actor.role,"note",h.note==null?"":h.note,"createdAt",h.createdAt)).toList();}
 public List<Map<String,Object>> notifications(String actor){return notifications.findByRecipientUsernameAndDeletedAtIsNullOrderByCreatedAtDesc(actor).stream().map(n->{Map<String,Object> row=new LinkedHashMap<>();row.put("id",n.id);row.put("title",n.title);row.put("message",n.message);row.put("requestId",n.request==null?0L:n.request.id);row.put("requestNumber",n.request==null?"":n.request.requestNumber);row.put("location",n.request==null?"":n.request.building+(n.request.room==null||n.request.room.isBlank()?"":" / "+n.request.room));row.put("problem",n.request==null?"":n.request.title);row.put("createdAt",n.createdAt);row.put("read",n.readAt!=null);return row;}).toList();}
 public Map<String,Object> markNotificationRead(long id,String actor){NotificationEntity n=notifications.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Notification not found"));require(n.deletedAt==null,"Notification not found");require(n.recipient.username.equals(actor),"This notification belongs to another user");UserEntity actingUser=user(actor);String before=adminActions==null||actingUser.role!=UserRole.ADMIN||n.readAt!=null?null:adminActions.notificationState(n.readAt,n.deletedAt);if(n.readAt==null)n.readAt=Instant.now();if(before!=null)adminActions.recordNotification(actor,"Marked notification as read",n.id,before,n.readAt,n.deletedAt);return Map.of("id",n.id,"read",true);}
 public Map<String,Object> deleteNotification(long id,String actor){NotificationEntity n=notifications.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Notification not found"));require(n.deletedAt==null,"Notification not found");require(n.recipient.username.equals(actor),"This notification belongs to another user");UserEntity actingUser=user(actor);String before=adminActions==null||actingUser.role!=UserRole.ADMIN?null:adminActions.notificationState(n.readAt,n.deletedAt);n.deletedAt=Instant.now();if(before!=null)adminActions.recordNotification(actor,"Deleted notification",n.id,before,n.readAt,n.deletedAt);return Map.of("id",n.id,"deleted",true);}
 public Map<String,Object> archiveRequest(long id,String actor){UserEntity actingUser=user(actor);RequestEntity request=req(id);boolean administrator=actingUser.role==UserRole.ADMIN;if(!administrator){require(Objects.equals(request.requester.id,actingUser.id),"You can only delete your own maintenance requests");require(Set.of(RequestStatus.PENDING,RequestStatus.NEEDS_INFORMATION,RequestStatus.REJECTED).contains(request.status),"You can delete your request only before work has been approved or assigned");}String before=stateForAdmin(actor,request);request.archived=true;Map<String,Object> result=record(request,actor,administrator?"Request archived by administrator":"Request deleted by requester");recordAdminChange(actor,"Deleted request "+request.requestNumber,before,request);return result;}
 public Map<String,Object> report(){List<RequestEntity> all=requests.findAllByArchivedFalseOrderByCreatedAtDesc();Map<String,Long> statuses=new TreeMap<>(),categories=new TreeMap<>();all.forEach(r->{statuses.merge(r.status.name(),1L,Long::sum);categories.merge(r.category,1L,Long::sum);});return Map.of("total",all.size(),"byStatus",statuses,"byCategory",categories);}
 private Map<String,Object> record(RequestEntity r,String actor,String note){r.updatedAt=Instant.now();requests.save(r);UserEntity actingUser=user(actor);history.save(new HistoryEntity(r,actingUser,r.status,note));if(!Objects.equals(r.requester.id,actingUser.id))notifications.save(new NotificationEntity(r.requester,r,"Request updated",r.requestNumber+" is now "+r.status+". "+note));if(r.technician!=null&&!Objects.equals(r.technician.id,actingUser.id)){String title=r.status==RequestStatus.ASSIGNED?"New work assignment":"Work order update";notifications.save(new NotificationEntity(r.technician,r,title,r.requestNumber+": "+note));}if(actingUser.role==UserRole.TECHNICIAN){String title=r.status==RequestStatus.PENDING_VERIFICATION?"Work submitted for verification":"Technician update";notifyManagers(r,title,r.requestNumber+": "+note,actingUser.id);}return view(r);}
 private RequestEntity req(long id){return requests.findByIdAndArchivedFalse(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Request not found"));}
 private void requireCanRead(RequestEntity request,String actor){user(actor);}
 private String stateForAdmin(String actor,RequestEntity request){return adminActions!=null&&user(actor).role==UserRole.ADMIN?adminActions.requestState(request):null;}
 private void recordAdminChange(String actor,String label,String before,RequestEntity after){if(adminActions!=null&&before!=null&&user(actor).role==UserRole.ADMIN)adminActions.recordRequest(actor,label,before,after);}
 private Map<String,Object> view(RequestEntity r){return new LinkedHashMap<>(Map.ofEntries(Map.entry("id",r.id),Map.entry("requestNumber",r.requestNumber),Map.entry("title",r.title),Map.entry("description",r.description),Map.entry("category",r.category),Map.entry("building",r.building),Map.entry("room",r.room==null?"":r.room),Map.entry("priority",r.priority),Map.entry("status",r.status),Map.entry("requester",r.requester.username),Map.entry("requesterId",r.requester.id),Map.entry("technician",r.technician==null?"":r.technician.username),Map.entry("instructions",r.instructions==null?"":r.instructions),Map.entry("reviewNote",r.reviewNote==null?"":r.reviewNote),Map.entry("rejectionReason",r.rejectionReason==null?"":r.rejectionReason),Map.entry("createdAt",r.createdAt),Map.entry("updatedAt",r.updatedAt)));}
 private Map<String,Object> userView(UserEntity u){return Map.of("id",u.id,"username",u.username,"fullName",u.fullName,"role",u.role);}
 private Map<String,Object> technicianView(UserEntity u){long workload=activeWorkload(u);TechnicianAvailability availability=availabilityOf(u);boolean free=u.active&&availability==TechnicianAvailability.AVAILABLE&&workload==0;return Map.of("id",u.id,"username",u.username,"fullName",u.fullName,"role",u.role,"skills",List.copyOf(u.technicianSkills),"availability",availability,"activeWorkload",workload,"availableForAssignment",free);}
 private TechnicianAvailability availabilityOf(UserEntity technician){long workload=activeWorkload(technician);TechnicianAvailability before=technician.availability;if(before==null)technician.availability=workload>0?TechnicianAvailability.BUSY:TechnicianAvailability.AVAILABLE;else if(workload>0&&before!=TechnicianAvailability.UNAVAILABLE)technician.availability=TechnicianAvailability.BUSY;else if(workload==0&&before==TechnicianAvailability.BUSY)technician.availability=TechnicianAvailability.AVAILABLE;if(before!=technician.availability)users.save(technician);return technician.availability;}
 private long activeWorkload(UserEntity technician){return requests.findByTechnicianUsernameOrderByCreatedAtDesc(technician.username).stream().filter(r->!r.archived&&Set.of(RequestStatus.ASSIGNED,RequestStatus.ACCEPTED,RequestStatus.IN_PROGRESS,RequestStatus.ON_HOLD,RequestStatus.PENDING_VERIFICATION,RequestStatus.REOPENED).contains(r.status)).count();}
 private boolean hasMatchingSkill(UserEntity technician,String category){String requestSkill=TechnicianSkills.key(category);return technician.technicianSkills.stream().map(TechnicianSkills::key).anyMatch(skill->skill.equals("general")||skill.equals(requestSkill));}
 private void notifyManagers(RequestEntity request,String title,String message){notifyManagers(request,title,message,null);}
 private void notifyManagers(RequestEntity request,String title,String message,Long excludeUserId){for(UserRole role:List.of(UserRole.ADMIN,UserRole.SUPERVISOR))for(UserEntity manager:users.findByRoleAndActiveTrue(role))if(!Objects.equals(manager.id,excludeUserId))notifications.save(new NotificationEntity(manager,request,title,message));}
 private String required(String x,String m){if(x==null||x.isBlank())throw bad(m);return x;}
 private byte[] normalizeImage(byte[] data)throws java.io.IOException{
  try(ImageInputStream input=ImageIO.createImageInputStream(new ByteArrayInputStream(data))){
   if(input==null)throw bad("The image data is unreadable. Choose a valid JPEG, PNG or GIF and try again");
   Iterator<ImageReader> readers=ImageIO.getImageReaders(input);
   if(!readers.hasNext())throw bad("The image data is unreadable. Choose a valid JPEG, PNG or GIF and try again");
   ImageReader reader=readers.next();
   try{
    reader.setInput(input,true,true);
    int sourceWidth=reader.getWidth(0),sourceHeight=reader.getHeight(0);
    if(sourceWidth<=0||sourceHeight<=0||(long)sourceWidth*sourceHeight>MAX_SOURCE_IMAGE_PIXELS)throw bad("Image dimensions are too large. Choose a smaller image.");
    int subsampling=Math.max(1,(int)Math.ceil((double)Math.max(sourceWidth,sourceHeight)/MAX_STORED_IMAGE_DIMENSION));
    ImageReadParam param=reader.getDefaultReadParam();
    param.setSourceSubsampling(subsampling,subsampling,0,0);
    BufferedImage image=reader.read(0,param);
    ByteArrayOutputStream output=new ByteArrayOutputStream();
    if(!ImageIO.write(image,"png",output))throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Could not convert the photo to a supported format");
    if(output.size()>MAX_STORED_IMAGE_BYTES)throw bad("The processed photo is too large to store. Choose a smaller image.");
    return output.toByteArray();
   }finally{reader.dispose();}
  }
 }
 private String clean(String s){return s==null?"":s.trim().toLowerCase(Locale.ROOT);}
 private double titleSimilarity(String first,String second){Set<String>a=new HashSet<>(Arrays.asList(clean(first).replaceAll("[^a-z0-9 ]"," ").split("\\s+")));Set<String>b=new HashSet<>(Arrays.asList(clean(second).replaceAll("[^a-z0-9 ]"," ").split("\\s+")));a.removeIf(String::isBlank);b.removeIf(String::isBlank);if(a.isEmpty()||b.isEmpty())return 0;Set<String>both=new HashSet<>(a);both.retainAll(b);Set<String>either=new HashSet<>(a);either.addAll(b);return (double)both.size()/either.size();}
 private void requireOwnerOrAdmin(RequestEntity r,String actor){UserEntity u=user(actor);require(u.role==UserRole.ADMIN||Objects.equals(r.requester.id,u.id),"You can only update your own maintenance requests");}
 private void require(boolean ok,String m){if(!ok)throw bad(m);}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
}
