package meteorport.features.flamethrower;

import incari.framework.setting.BooleanSetting;
import incari.framework.setting.IntSetting;
import java.util.List;
import meteorport.MeteorCategory;
import meteorport.MeteorGame;
import meteorport.MeteorModule;
import meteorport.game.BlockStateView;
import meteorport.game.EntityView;
import meteorport.game.SelfView;
import meteorport.game.SlotView;
import meteorport.game.WorldView;
import meteorport.util.EntityUtils;
import meteorport.util.InvUtils;
import meteorport.util.Rotations;

/**
 * Flamethrower: ignites every alive piece of food.
 *
 * <p>For the nearest animal that isn't burning, it breaks any grass at its feet, lights the block
 * under it with flint and steel or a fire charge, and goes back to the held slot. A nearly
 * cooked animal has the fire around it broken so the drops don't burn.
 *
 * <p>Known gaps against Meteor 1:1: the entity list becomes group toggles; babies can't be told
 * from adults (docs/meteor/PATCHES.md, P-17).
 */
public final class Flamethrower extends MeteorModule {

    private static final String FLINT_AND_STEEL = "minecraft:flint_and_steel";
    private static final String FIRE_CHARGE = "minecraft:fire_charge";

    private boolean babyWarned;

    private final IntSetting distance =
            settings().integer("distance", "Distance", 0, 6, 4).describedAs("How far away an animal may be.");
    private final BooleanSetting antiBreak = settings()
            .bool("anti-break", "Anti break", false)
            .describedAs("Skips flint and steel one use from breaking.");
    private final BooleanSetting putOutFire = settings()
            .bool("put-out-fire", "Put out fire", true)
            .describedAs("Extinguishes the animal when it's nearly cooked.");
    private final BooleanSetting targetBabies = settings()
            .bool("target-babies", "Target babies", false)
            .describedAs("Port can't tell babies from adults (entity age reads, P-26); warning when on.");
    private final IntSetting igniteDelay = settings().integer("ignite-delay", "Ignite delay", 0, 40, 5);
    private final BooleanSetting rotate = settings().bool("rotate", "Rotate", true);
    private final BooleanSetting cookCows = settings().bool("cook-cows", "Cows and mooshrooms", true);
    private final BooleanSetting cookPigs = settings().bool("cook-pigs", "Pigs", true);
    private final BooleanSetting cookSheep = settings().bool("cook-sheep", "Sheep", true);
    private final BooleanSetting cookChickens = settings().bool("cook-chickens", "Chickens and rabbits", true);

    private int ticks;

    public Flamethrower() {
        super("flamethrower", "Flamethrower", "Ignites every alive piece of food.", MeteorCategory.WORLD);
        tickEveryTick();
    }

    @Override
    protected void onEnable() {
        babyWarned = false;
        ticks = 0;
    }

    @Override
    protected void onTick() {
        MeteorGame game = meteor();
        if (game == null) {
            return;
        }
        SelfView self = game.self();
        WorldView world = game.worldView();
        if (self == null || self.dead() || world == null) {
            return;
        }
        if (targetBabies.get() && !babyWarned) {
            babyWarned = true;
            warning(
                    "Baby animals can't be told from adults (entity age reads, docs/meteor/PATCHES.md, P-17); cooking everything.");
        }
        List<EntityView> animals = EntityUtils.targets(
                game, distance.get(), entity -> entity.isLiving() && !entity.dead() && isCookable(entity));
        for (EntityView animal : animals) {
            if (act(game, self, world, animal)) {
                return;
            }
        }
    }

    /** One step on one animal; false if there was nothing to do for it. */
    private boolean act(MeteorGame game, SelfView self, WorldView world, EntityView animal) {
        int x = (int) Math.floor(animal.x());
        int y = (int) Math.floor(animal.y());
        int z = (int) Math.floor(animal.z());
        if (putOutFire.get() && animal.health() < 2 && putOut(game, self, world, x, y, z)) {
            return true;
        }
        BlockStateView feet = world.block(x, y, z);
        int steel = findIgniter(self);
        if (animal.onFire() || steel < 0 || feet.isLiquid() || isFire(feet)) {
            return false;
        }
        boolean plant = !feet.isAir() && !feet.isSolid() && feet.hardness() == 0;
        if (ticks >= igniteDelay.get() - 1 && plant) {
            breakBlock(game, self, x, y, z);
            return true;
        }
        if (ticks++ < igniteDelay.get()
                || !feet.isAir()
                || !world.block(x, y - 1, z).isSolid()) {
            return false;
        }
        if (rotate.get()) {
            look(self, x + 0.5, y, z + 0.5);
        }
        int held = self.selectedSlot();
        InvUtils.select(self, steel);
        self.useBlock(x, y - 1, z, "up", false);
        self.swingHand(false);
        InvUtils.select(self, held);
        ticks = 0;
        return true;
    }

    private boolean putOut(MeteorGame game, SelfView self, WorldView world, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 0; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (isFire(world.block(x + dx, y + dy, z + dz))) {
                        breakBlock(game, self, x + dx, y + dy, z + dz);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Fire and plants break on the first packet. */
    private void breakBlock(MeteorGame game, SelfView self, int x, int y, int z) {
        if (rotate.get()) {
            look(self, x + 0.5, y + 0.5, z + 0.5);
        }
        game.sendPlayerAction("start", x, y, z, "up");
        self.swingHand(false);
    }

    private static void look(SelfView self, double x, double y, double z) {
        Rotations.Rotation aim = Rotations.to(self.x(), self.eyeY(), self.z(), x, y, z);
        Rotations.queue(aim.yaw(), aim.pitch(), Rotations.PRIORITY_MEDIUM, 2, false);
    }

    private static boolean isFire(BlockStateView block) {
        return block.id().equals("minecraft:fire") || block.id().equals("minecraft:soul_fire");
    }

    private int findIgniter(SelfView self) {
        for (int i = 0; i < 9; i++) {
            SlotView slot = self.slot(i);
            if (slot.empty()) {
                continue;
            }
            if (slot.itemId().equals(FIRE_CHARGE)) {
                return i;
            }
            if (!slot.itemId().equals(FLINT_AND_STEEL)) {
                continue;
            }
            if (antiBreak.get() && slot.maxDurability() > 0 && slot.durabilityLeft() <= 1) {
                continue;
            }
            return i;
        }
        return -1;
    }

    private boolean isCookable(EntityView entity) {
        return switch (entity.type()) {
            case "minecraft:cow", "minecraft:mooshroom" -> cookCows.get();
            case "minecraft:pig" -> cookPigs.get();
            case "minecraft:sheep" -> cookSheep.get();
            case "minecraft:chicken", "minecraft:rabbit" -> cookChickens.get();
            default -> false;
        };
    }
}
