package com.dbu.maintenance.server.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dbu.maintenance.application.dto.Requests.Assignment;
import com.dbu.maintenance.domain.enums.PriorityLevel;
import com.dbu.maintenance.domain.enums.RequestStatus;
import com.dbu.maintenance.domain.enums.TechnicianAvailability;
import com.dbu.maintenance.domain.enums.UserRole;
import com.dbu.maintenance.server.persistence.HistoryEntity;
import com.dbu.maintenance.server.persistence.HistoryRepository;
import com.dbu.maintenance.server.persistence.NotificationEntity;
import com.dbu.maintenance.server.persistence.NotificationRepository;
import com.dbu.maintenance.server.persistence.RequestEntity;
import com.dbu.maintenance.server.persistence.RequestPhotoRepository;
import com.dbu.maintenance.server.persistence.RequestRepository;
import com.dbu.maintenance.server.persistence.UserEntity;
import com.dbu.maintenance.server.persistence.UserRepository;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Optional;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class MaintenanceServiceTest {
    @Mock
    private UserRepository users;
    @Mock
    private RequestRepository requests;
    @Mock
    private HistoryRepository history;
    @Mock
    private RequestPhotoRepository photos;
    @Mock
    private NotificationRepository notifications;

    private MaintenanceService service;
    private UserEntity technician;
    private UserEntity supervisor;
    private RequestEntity request;

    @BeforeEach
    void setUp() {
        service = new MaintenanceService(users, requests, history, photos, notifications);

        UserEntity requester = new UserEntity("student", "hash", "Student", UserRole.STUDENT);
        requester.id = 1L;
        technician = new UserEntity("tech", "hash", "Technician", UserRole.TECHNICIAN);
        technician.id = 2L;
        technician.technicianSkills.add("Electrical");
        supervisor = new UserEntity("supervisor", "hash", "Supervisor",
                UserRole.SUPERVISOR);
        supervisor.id = 3L;

        request = new RequestEntity();
        request.id = 10L;
        request.requestNumber = "REQ-12345678";
        request.title = "Broken light";
        request.description = "The light is out";
        request.category = "Electrical";
        request.building = "Library";
        request.room = "12";
        request.priority = PriorityLevel.NORMAL;
        request.status = RequestStatus.APPROVED;
        request.requester = requester;

    }

    @Test
    void assignmentLocksTechnicianAndRequestBeforeCheckingWorkload() {
        when(requests.findByTechnicianUsernameOrderByCreatedAtDesc("tech")).thenReturn(List.of());
        when(users.findByUsername("supervisor")).thenReturn(Optional.of(supervisor));
        when(requests.save(any(RequestEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(history.save(any(HistoryEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(technician));
        when(requests.findByIdForUpdate(10L)).thenReturn(Optional.of(request));

        var result = service.assign(10L, "supervisor", new Assignment(2L, "Replace the fixture"));

        assertEquals(RequestStatus.ASSIGNED, result.get("status"));
        assertEquals(technician, request.technician);
        assertEquals(TechnicianAvailability.BUSY, technician.availability);

        InOrder lockOrder = inOrder(users, requests);
        lockOrder.verify(users).findByIdForUpdate(2L);
        lockOrder.verify(requests).findByIdForUpdate(10L);
        lockOrder.verify(requests, times(2)).findByTechnicianUsernameOrderByCreatedAtDesc("tech");
    }

    @Test
    void assignmentRejectsUnavailableTechnician() {
        technician.availability = TechnicianAvailability.UNAVAILABLE;
        when(users.findByIdForUpdate(2L)).thenReturn(Optional.of(technician));
        when(requests.findByIdForUpdate(10L)).thenReturn(Optional.of(request));

        assertThrows(ResponseStatusException.class,
                () -> service.assign(10L, "supervisor", new Assignment(2L, "Replace the fixture")));
    }

    @Test
    void uploadStoresReadablePngBytesForSupportedImages() throws Exception {
        when(requests.findByIdAndArchivedFalse(10L)).thenReturn(Optional.of(request));
        when(users.findByUsername("student")).thenReturn(Optional.of(request.requester));
        when(photos.save(any())).thenAnswer(invocation -> {
            var photo = invocation.getArgument(0, com.dbu.maintenance.server.persistence.RequestPhotoEntity.class);
            photo.id = 7L;
            return photo;
        });
        when(history.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3000, 1500, BufferedImage.TYPE_INT_RGB), "png", encoded);
        byte[] imageBytes = encoded.toByteArray();
        MockMultipartFile file = new MockMultipartFile("files", "test.png", "image/png", imageBytes);

        var result = service.uploadPhotos(10L, "student", List.of(file));

        assertEquals("test.png", result.get(0).get("fileName"));
        ArgumentCaptor<com.dbu.maintenance.server.persistence.RequestPhotoEntity> photoCaptor =
                ArgumentCaptor.forClass(com.dbu.maintenance.server.persistence.RequestPhotoEntity.class);
        verify(photos).save(photoCaptor.capture());
        var savedPhoto = photoCaptor.getValue();
        assertEquals("image/png", savedPhoto.contentType);
        BufferedImage normalizedImage = ImageIO.read(new ByteArrayInputStream(savedPhoto.data));
        assertNotNull(normalizedImage);
        org.junit.jupiter.api.Assertions.assertTrue(normalizedImage.getWidth() <= 2048);
        org.junit.jupiter.api.Assertions.assertTrue(normalizedImage.getHeight() <= 2048);
        org.junit.jupiter.api.Assertions.assertTrue(savedPhoto.data.length < 20 * 1024 * 1024);
    }

    @Test
    void uploadRejectsUnreadableImageInsteadOfSavingBrokenPhoto() {
        when(requests.findByIdAndArchivedFalse(10L)).thenReturn(Optional.of(request));
        when(users.findByUsername("student")).thenReturn(Optional.of(request.requester));
        MockMultipartFile file = new MockMultipartFile("files", "broken.png", "image/png", new byte[] {1, 2, 3});

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.uploadPhotos(10L, "student", List.of(file)));

        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void viewingExistingJpegPhotoConvertsItToPng() throws Exception {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpg", encoded);
        var storedPhoto = new com.dbu.maintenance.server.persistence.RequestPhotoEntity(
                request, "old-photo.jpg", "image/jpeg", encoded.toByteArray());
        storedPhoto.id = 8L;
        when(requests.findByIdAndArchivedFalse(10L)).thenReturn(Optional.of(request));
        when(users.findByUsername("student")).thenReturn(Optional.of(request.requester));
        when(photos.findById(8L)).thenReturn(Optional.of(storedPhoto));
        when(photos.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service.photo(10L, 8L, "student");

        assertEquals("image/png", result.contentType);
        assertNotNull(ImageIO.read(new ByteArrayInputStream(result.data)));
        verify(photos).save(result);
    }

    @Test
    void technicianNotificationsIncludeLinkedRequestLocationAndProblem() {
        NotificationEntity notification = new NotificationEntity(technician, request, "New work assignment",
                "A work order was assigned.");
        notification.id = 12L;
        when(notifications.findByRecipientUsernameAndDeletedAtIsNullOrderByCreatedAtDesc("tech"))
                .thenReturn(List.of(notification));

        var result = service.notifications("tech");

        assertEquals("Library / 12", result.get(0).get("location"));
        assertEquals("Broken light", result.get(0).get("problem"));
        assertEquals(10L, result.get(0).get("requestId"));
    }
}
