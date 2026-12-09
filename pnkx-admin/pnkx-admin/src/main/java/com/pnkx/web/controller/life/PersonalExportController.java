package com.pnkx.web.controller.life;

import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.web.service.agent.PersonalExportService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/personalExports")
public class PersonalExportController {
  private final PersonalExportService exports;

  public PersonalExportController(PersonalExportService exports) {
    this.exports = exports;
  }

  @GetMapping("/{id}/download")
  public ResponseEntity<byte[]> download(@PathVariable String id) {
    var file = exports.download(id, SecurityUtils.getUserId());
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=personal-export." + file.format())
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("X-Content-Type-Options", "nosniff")
        .contentType(
            MediaType.parseMediaType(
                file.format().equals("json")
                    ? "application/json;charset=UTF-8"
                    : "text/csv;charset=UTF-8"))
        .body(file.bytes());
  }
}
