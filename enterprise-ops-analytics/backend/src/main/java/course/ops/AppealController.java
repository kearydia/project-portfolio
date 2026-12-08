package course.ops;

import course.ops.Appeals.*;
import course.ops.SessionAccess.Actor;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class AppealController {
    private final AppealService service;

    AppealController(AppealService service) {
        this.service = service;
    }

    @GetMapping("/appeals")
    Api.Reply list(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @ModelAttribute Filter filter,
                   @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="10") int pageSize) {
        return Api.Reply.ok(service.list(actor, filter, Api.Paging.of(page, pageSize)));
    }

    @PostMapping("/appeals")
    Api.Reply create(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @RequestBody @Valid Input input) {
        return Api.Reply.ok(service.create(actor, input));
    }

    @PostMapping("/appeals/{id}/withdraw")
    Api.Reply withdraw(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id) {
        return Api.Reply.ok(service.withdraw(actor, id));
    }

    @SessionAccess.ManagerOrOwner
    @PostMapping("/appeals/{id}/decide")
    Api.Reply decide(@RequestAttribute(SessionAccess.ACTOR) Actor actor, @PathVariable long id,
                     @RequestBody @Valid Decision input) {
        return Api.Reply.ok(service.decide(actor, id, input));
    }
}