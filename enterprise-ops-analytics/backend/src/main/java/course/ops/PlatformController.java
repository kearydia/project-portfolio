package course.ops;

import course.ops.Api.Paging;
import course.ops.Platforms.*;
import course.ops.SessionAccess.Actor;
import course.ops.SessionAccess.OwnerOnly;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class PlatformController {
    private final PlatformService service;

    PlatformController(PlatformService service) {
        this.service = service;
    }

    @OwnerOnly
    @GetMapping("/platforms")
    Api.Reply list(@RequestParam(required=false) String q, @RequestParam(defaultValue="1") int page,
                   @RequestParam(defaultValue="10") int pageSize) {
        return service.list(q, Paging.of(page, pageSize));
    }

    @GetMapping("/platforms/options")
    Api.Reply options() {
        return Api.Reply.ok(service.options());
    }

    @OwnerOnly
    @PostMapping("/platforms")
    Api.Reply create(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @RequestBody @Valid Input input) {
        return Api.Reply.ok(service.create(actor, input));
    }

    @OwnerOnly
    @PutMapping("/platforms/{id}")
    Api.Reply update(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id,
                     @RequestBody @Valid Input input) {
        return Api.Reply.ok(service.update(actor, id, input));
    }

    @OwnerOnly
    @DeleteMapping("/platforms/{id}")
    Api.Reply delete(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id) {
        service.delete(actor, id);
        return Api.Reply.ok(null);
    }

    @OwnerOnly
    @PostMapping("/platforms/{id}/token")
    Api.Reply token(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id) {
        return Api.Reply.ok(service.issueToken(actor, id));
    }
}