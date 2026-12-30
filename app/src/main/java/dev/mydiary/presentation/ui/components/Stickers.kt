package dev.mydiary.presentation.ui.components

import dev.mydiary.tr

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.mydiary.R
import dev.mydiary.domain.model.Mood
import dev.mydiary.domain.model.moodCats

internal data class Sticker(val key: String, val image: Int, private val caption: () -> String, val mood: Mood? = null) {
    val label get() = caption()
}

private val stickers = listOf(
    Sticker("cool", R.drawable.sticker_cool, { tr("Крутой", "Cool") }, Mood.COOL),
    Sticker("smile", R.drawable.sticker_smile, { tr("Улыбающийся", "Smiling") }, Mood.SMILE),
    Sticker("laugh", R.drawable.sticker_laugh, { tr("Смеющийся", "Laughing") }, Mood.LAUGH),
    Sticker("sad", R.drawable.sticker_sad, { tr("Грустный", "Sad") }, Mood.SAD),
    Sticker("tear", R.drawable.sticker_tear, { tr("Со слезинкой", "Teary") }, Mood.TEARFUL),
    Sticker("cry", R.drawable.sticker_cry, { tr("Плачущий", "Crying") }, Mood.CRYING),
    Sticker("angry", R.drawable.sticker_angry, { tr("Злой", "Angry") }, Mood.ANGRY),
    Sticker("calm", R.drawable.sticker_calm, { tr("Спокойный", "Calm") }, Mood.CALM),
    Sticker("neutral", R.drawable.sticker_neutral, { tr("Нейтральный", "Neutral") }, Mood.NEUTRAL),
    Sticker("love", R.drawable.sticker_love, { tr("Нежность", "Affection") }, Mood.AFFECTION),
    Sticker("sleepy", R.drawable.sticker_sleepy, { tr("Сонный", "Sleepy") }),
    Sticker("surprised", R.drawable.sticker_surprised, { tr("Удивлённый", "Surprised") }),
    Sticker("cosmos", R.drawable.sticker_cosmos, { tr("Бабочка", "Butterfly") }),
    Sticker("flowers", R.drawable.sticker_flowers, { tr("Ромашка", "Daisy") }),
    Sticker("potion", R.drawable.sticker_potion, { tr("Колба", "Flask") }),
    Sticker("night", R.drawable.sticker_night, { tr("Ночной город", "City at night") }),
    Sticker("kiss", R.drawable.sticker_kiss, { tr("Поцелуй", "Kiss") }),
    Sticker("shoe", R.drawable.sticker_shoe, { tr("Кроссовка", "Sneaker") }),
    Sticker("web", R.drawable.sticker_web, { tr("Паутина", "Spiderweb") }),
    Sticker("bow", R.drawable.sticker_bow, { tr("Бант", "Bow") }),
    Sticker("panda", R.drawable.sticker_panda, { tr("Панда", "Panda") }),
    Sticker("loaf", R.drawable.sticker_loaf, { tr("Кролик", "Rabbit") }),
    Sticker("eight", R.drawable.sticker_eight, { tr("Бильярдный шар", "Eight ball") }),
    Sticker("striped", R.drawable.sticker_striped, { tr("Растущее сердце", "Growing heart") }),
    Sticker("puppy", R.drawable.sticker_puppy, { tr("Щенок", "Puppy") }),
    Sticker("pawheart", R.drawable.sticker_pawheart, { tr("Следы лап", "Paw prints") }),
    Sticker("cup", R.drawable.sticker_cup, { tr("Горячий напиток", "Hot drink") }),
    Sticker("cat", R.drawable.sticker_cat, { tr("Чёрный кот", "Black cat") }),
    Sticker("berry", R.drawable.sticker_berry, { tr("Клубника", "Strawberry") }),
    Sticker("marble", R.drawable.sticker_marble, { tr("Вращающиеся сердца", "Revolving hearts") }),
    Sticker("ghost", R.drawable.sticker_ghost, { tr("Привидение", "Ghost") }),
    Sticker("run", R.drawable.sticker_run, { tr("Кот", "Cat") }),
    Sticker("spirit", R.drawable.sticker_spirit, { tr("Ель", "Fir tree") }),
    Sticker("beagle", R.drawable.sticker_beagle, { tr("Собака", "Dog") }),
    Sticker("moon", R.drawable.sticker_moon, { tr("Полумесяц", "Crescent moon") }),
    Sticker("paws", R.drawable.sticker_paws, { tr("Лапки", "Paws") }),
    Sticker("bunny", R.drawable.sticker_bunny, { tr("Зайчик", "Bunny") }),
    Sticker("rose", R.drawable.sticker_rose, { tr("Роза", "Rose") }),
    Sticker("message", R.drawable.sticker_message, { tr("Сообщение", "Message") }),
    Sticker("heart", R.drawable.sticker_heart, { tr("Сердце", "Heart") }),
    Sticker("butterfly", R.drawable.sticker_butterfly, { tr("Бабочка со звездой", "Butterfly and star") }),
    Sticker("coffee", R.drawable.sticker_coffee, { tr("Кофе", "Coffee") }),
    Sticker("dream", R.drawable.sticker_dream, { tr("Сон", "Sleep") }),
    Sticker("diary", R.drawable.sticker_diary, { tr("Дневник", "Diary") }),
    Sticker("cherry", R.drawable.sticker_cherry, { tr("Вишни", "Cherries") }),
    Sticker("moth", R.drawable.sticker_moth, { tr("Ночная бабочка", "Moth") }),
    Sticker("tape", R.drawable.sticker_tape, { tr("Видеокассета", "Videotape") }),
    Sticker("rain", R.drawable.sticker_rain, { tr("Дождь", "Rain") }),
    Sticker("camera", R.drawable.sticker_camera, { tr("Фотоаппарат", "Camera") }),
    Sticker("bat", R.drawable.sticker_bat, { tr("Летучая мышь", "Bat") }),
    Sticker("music", R.drawable.sticker_music, { tr("Наушники", "Headphones") }),
    Sticker("saturn", R.drawable.sticker_saturn, { tr("Сатурн", "Saturn") }),
)
private val mono = listOf(
    Sticker("mono_daisy", R.drawable.sticker_mono_daisy, { tr("Подсолнух", "Sunflower") }),
    Sticker("mono_paw", R.drawable.sticker_mono_paw, { tr("Следы лап", "Paw prints") }),
    Sticker("mono_tulips", R.drawable.sticker_mono_tulips, { tr("Тюльпан", "Tulip") }),
    Sticker("mono_rock", R.drawable.sticker_mono_rock, { tr("Рок", "Rock on") }),
    Sticker("mono_instant", R.drawable.sticker_mono_instant, { tr("Вспышка", "Flash") }),
    Sticker("mono_watercolor", R.drawable.sticker_mono_watercolor, { tr("Сердце", "Heart") }),
    Sticker("mono_hightop", R.drawable.sticker_mono_hightop, { tr("Ботинок", "Boot") }),
    Sticker("mono_fullmoon", R.drawable.sticker_mono_fullmoon, { tr("Полнолуние", "Full moon") }),
    Sticker("mono_balloon", R.drawable.sticker_mono_balloon, { tr("Шарик", "Balloon") }),
    Sticker("mono_wings", R.drawable.sticker_mono_wings, { tr("Голубь", "Dove") }),
    Sticker("mono_gummy", R.drawable.sticker_mono_gummy, { tr("Плюшевый мишка", "Teddy bear") }),
    Sticker("mono_ribbon", R.drawable.sticker_mono_ribbon, { tr("Лента", "Ribbon") }),
    Sticker("mono_dice", R.drawable.sticker_mono_dice, { tr("Игральная кость", "Die") }),
    Sticker("mono_flash", R.drawable.sticker_mono_flash, { tr("Молния", "Lightning") }),
    Sticker("mono_dino", R.drawable.sticker_mono_dino, { tr("Динозавр", "Dinosaur") }),
    Sticker("mono_rings", R.drawable.sticker_mono_rings, { tr("Планета с кольцами", "Ringed planet") }),
    Sticker("mono_crown", R.drawable.sticker_mono_crown, { tr("Корона", "Crown") }),
    Sticker("mono_shell", R.drawable.sticker_mono_shell, { tr("Ракушка", "Shell") }),
    Sticker("mono_shaka", R.drawable.sticker_mono_shaka, { tr("Шака", "Shaka") }),
    Sticker("mono_bronto", R.drawable.sticker_mono_bronto, { tr("Бронтозавр", "Brontosaurus") }),
    Sticker("mono_reading", R.drawable.sticker_mono_reading, { tr("Книги", "Books") }),
    Sticker("mono_candy", R.drawable.sticker_mono_candy, { tr("Леденец", "Lollipop") }),
    Sticker("mono_scoop", R.drawable.sticker_mono_scoop, { tr("Мороженое", "Ice cream") }),
    Sticker("mono_swirl", R.drawable.sticker_mono_swirl, { tr("Рожок", "Soft serve") }),
    Sticker("mono_layers", R.drawable.sticker_mono_layers, { tr("Сердце в квадрате", "Heart decoration") }),
    Sticker("mono_checkered", R.drawable.sticker_mono_checkered, { tr("Сердце с лентой", "Heart with ribbon") }),
    Sticker("mono_monarch", R.drawable.sticker_mono_monarch, { tr("Бабочка", "Butterfly") }),
    Sticker("mono_disco", R.drawable.sticker_mono_disco, { tr("Диско-шар", "Disco ball") }),
    Sticker("mono_agate", R.drawable.sticker_mono_agate, { tr("Планета", "Planet") }),
    Sticker("mono_lavender", R.drawable.sticker_mono_lavender, { tr("Веточка", "Sprig") }),
    Sticker("mono_alpaca", R.drawable.sticker_mono_alpaca, { tr("Лама", "Llama") }),
    Sticker("mono_flipphone", R.drawable.sticker_mono_flipphone, { tr("Смартфон", "Smartphone") }),
    Sticker("mono_soda", R.drawable.sticker_mono_soda, { tr("Напиток", "Drink") }),
    Sticker("mono_petals", R.drawable.sticker_mono_petals, { tr("Цветок", "Flower") }),
    Sticker("mono_unicorn", R.drawable.sticker_mono_unicorn, { tr("Единорог", "Unicorn") }),
    Sticker("mono_calf", R.drawable.sticker_mono_calf, { tr("Корова", "Cow") }),
    Sticker("mono_macaron", R.drawable.sticker_mono_macaron, { tr("Печенье", "Cookie") }),
    Sticker("mono_teddy", R.drawable.sticker_mono_teddy, { tr("Медвежонок", "Bear") }),
    Sticker("mono_pixel", R.drawable.sticker_mono_pixel, { tr("Чёрное сердце", "Black heart") }),
    Sticker("mono_cinema", R.drawable.sticker_mono_cinema, { tr("Кинохлопушка", "Clapperboard") }),
    Sticker("mono_vinyl", R.drawable.sticker_mono_vinyl, { tr("Диск", "Disc") }),
    Sticker("mono_palm", R.drawable.sticker_mono_palm, { tr("Пальма", "Palm tree") }),
    Sticker("mono_headphones", R.drawable.sticker_mono_headphones, { tr("Наушники", "Headphones") }),
    Sticker("mono_tea", R.drawable.sticker_mono_tea, { tr("Чай", "Tea") }),
    Sticker("mono_pearl", R.drawable.sticker_mono_pearl, { tr("Ракушка", "Shell") }),
    Sticker("mono_retro", R.drawable.sticker_mono_retro, { tr("Камера", "Camera") }),
    Sticker("mono_can", R.drawable.sticker_mono_can, { tr("Консервы", "Canned food") }),
    Sticker("mono_trainer", R.drawable.sticker_mono_trainer, { tr("Кроссовка", "Sneaker") }),
    Sticker("mono_cupcake", R.drawable.sticker_mono_cupcake, { tr("Кекс", "Cupcake") }),
    Sticker("mono_gradient", R.drawable.sticker_mono_gradient, { tr("Пульсирующее сердце", "Beating heart") }),
    Sticker("mono_quartz", R.drawable.sticker_mono_quartz, { tr("Алмаз", "Diamond") }),
    Sticker("mono_brick", R.drawable.sticker_mono_brick, { tr("Кирпич", "Brick") }),
    Sticker("mono_typewriter", R.drawable.sticker_mono_typewriter, { tr("Клавиатура", "Keyboard") }),
    Sticker("mono_gift", R.drawable.sticker_mono_gift, { tr("Подарок", "Gift") }),
    Sticker("mono_rainbow", R.drawable.sticker_mono_rainbow, { tr("Радуга", "Rainbow") }),
    Sticker("mono_cloud", R.drawable.sticker_mono_cloud, { tr("Облако", "Cloud") }),
    Sticker("mono_butterfly", R.drawable.sticker_mono_butterfly, { tr("Бабочка со звездой", "Butterfly and star") }),
    Sticker("mono_stars", R.drawable.sticker_mono_stars, { tr("Искры", "Sparkles") }),
    Sticker("mono_web", R.drawable.sticker_mono_web, { tr("Сердце со стрелой", "Heart with arrow") }),
    Sticker("mono_flower", R.drawable.sticker_mono_flower, { tr("Сакура", "Cherry blossom") }),
    Sticker("mono_jellyfish", R.drawable.sticker_mono_jellyfish, { tr("Осьминог", "Octopus") }),
    Sticker("mono_focus", R.drawable.sticker_mono_focus, { tr("Сияющее сердце", "Sparkling heart") }),
    Sticker("mono_trio", R.drawable.sticker_mono_trio, { tr("Два сердца", "Two hearts") }),
    Sticker("mono_four", R.drawable.sticker_mono_four, { tr("Вращающиеся сердца", "Revolving hearts") }),
    Sticker("mono_plane", R.drawable.sticker_mono_plane, { tr("Самолёт", "Airplane") }),
    Sticker("mono_guitar", R.drawable.sticker_mono_guitar, { tr("Гитара", "Guitar") }),
    Sticker("mono_blackberry", R.drawable.sticker_mono_blackberry, { tr("Черника", "Blueberries") }),
    Sticker("mono_grapes", R.drawable.sticker_mono_grapes, { tr("Виноград", "Grapes") }),
    Sticker("mono_sun", R.drawable.sticker_mono_sun, { tr("Солнце", "Sun") }),
    Sticker("mono_pot", R.drawable.sticker_mono_pot, { tr("Растение в горшке", "Potted plant") }),
    Sticker("mono_crescent", R.drawable.sticker_mono_crescent, { tr("Месяц", "Crescent") }),
    Sticker("mono_letter", R.drawable.sticker_mono_letter, { tr("Любовное письмо", "Love letter") }),
)
internal val byKey = (stickers + mono).associateBy { it.key }
@Composable
internal fun EntryMood(mood: Mood, key: String?, size: Int, modifier: Modifier = Modifier) {
    val sticker = byKey[key]?.takeIf { it.key in moodCats }
    if (sticker == null) {
        MoodOrb(mood, modifier, size)
        return
    }
    Box(modifier.size(size.dp)) {
        Image(painterResource(sticker.image), tr("Настроение: ${mood.label}. Стикер: ${sticker.label}", "Mood: ${mood.label}. Sticker: ${sticker.label}"),
            Modifier.fillMaxSize())
        if (sticker.mood != mood) {
            MoodOrb(mood, Modifier.align(Alignment.BottomEnd), size = size * 2 / 5)
        }
    }
}

private val quickMoods = listOf(
    Mood.NEUTRAL, Mood.SMILE, Mood.LAUGH, Mood.AFFECTION, Mood.CALM,
    Mood.COOL, Mood.ANGRY, Mood.SAD, Mood.TEARFUL, Mood.CRYING
)

@Composable
internal fun QuickMoodMenu(open: Boolean, mood: Mood, cat: String?, dismiss: () -> Unit,
    more: () -> Unit, choose: (Mood, String?) -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = dismiss, modifier = Modifier.width(292.dp),
        shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Как прошёл день?", "How was your day?"), Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = more, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(tr("Больше", "More"), style = MaterialTheme.typography.labelMedium)
                }
            }
            MoodRows(mood, cat, cats = cat != null, expanded = false, choose = choose)
        }
    }
}

@Composable
private fun MoodRows(mood: Mood, cat: String?, cats: Boolean, expanded: Boolean, choose: (Mood, String?) -> Unit) {
    val options = quickMoods.map { m -> m to if (cats) daily.first { it.mood == m } else null } +
        if (cats && expanded) daily.filter { it.mood == null }.map { mood to it } else emptyList()
    for (row in options.chunked(5)) {
        Row(Modifier.fillMaxWidth()) {
            for ((value, asset) in row) {
                val active = if (asset == null) cat == null && mood == value else cat == asset.key
                val description = if (asset == null) tr("Выбрать настроение: ${value.label}", "Choose mood: ${value.label}") else tr("Стикер: ${asset.label}", "Sticker: ${asset.label}")
                Box(Modifier.weight(1f).height(52.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(48.dp).clip(CircleShape)
                        .then(if (active) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
                        .clickable(role = Role.Button) { choose(value, asset?.key) }
                        .clearAndSetSemantics { contentDescription = description; selected = active },
                        contentAlignment = Alignment.Center) {
                        if (asset == null) MoodOrb(value, size = 32)
                        else Image(painterResource(asset.image), null, Modifier.size(41.dp))
                    }
                }
            }
            repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun MoodPicker(mood: Mood, key: String?, choose: (Mood, String?) -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)) {
        Text(tr("Стиль настроения", "Mood style"), style = MaterialTheme.typography.titleLarge)
        Text(tr("Выбранный стиль будет использоваться и в новых записях.", "New entries will use this style too."),
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (cats in listOf(false, true)) {
            if (cats) HorizontalDivider(Modifier.padding(top = 12.dp))
            Row(Modifier.fillMaxWidth().clickable {
                choose(mood, if (cats) daily.first { it.mood == mood }.key else null)
            }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (cats) tr("Коты", "Cats") else tr("Эмодзи", "Emoji"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Checkbox(checked = cats == (key != null), onCheckedChange = null)
            }
            MoodRows(mood, key, cats, expanded = true, choose = choose)
        }
    }
}

@Composable
internal fun PageStickerPicker(choose: (String) -> Unit) {
    var monoSelected by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Text(tr("Стикеры на странице", "Page stickers"), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        Text(tr("Перетащите стикер на странице. Нажмите на него, чтобы изменить размер или убрать.", "Drag a sticker to move it. Tap to resize or remove it."),
            Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!monoSelected, { monoSelected = false }, { Text(tr("Коллаж", "Collage")) })
            FilterChip(monoSelected, { monoSelected = true }, { Text(tr("Моно", "Mono")) })
        }
        key(monoSelected) { StickerGrid(if (monoSelected) mono else collage) { choose(it.key) } }
    }
}

@Composable
private fun StickerGrid(choices: List<Sticker>, choose: (Sticker) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(82.dp), modifier = Modifier.heightIn(max = 480.dp),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(choices, key = { it.key }) { sticker ->
            Surface(onClick = { choose(sticker) }, shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.semantics { contentDescription = tr("Стикер: ${sticker.label}", "Sticker: ${sticker.label}") }) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(sticker.image), null, Modifier.fillMaxWidth().aspectRatio(1f))
                }
            }
        }
    }
}

private val daily = stickers.filter { it.key in moodCats }
private val collage = stickers.filterNot { it.key in moodCats }
