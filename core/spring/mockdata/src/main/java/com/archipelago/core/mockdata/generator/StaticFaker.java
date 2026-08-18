package com.archipelago.core.mockdata.generator;

import com.github.javafaker.*;
import com.github.javafaker.Number;
import com.github.javafaker.service.RandomService;


public class StaticFaker {
    static Faker faker = Faker.instance();

    public static String numerify(String numberString) {
        return faker.numerify(numberString);
    }

    public static String letterify(String letterString) {
        return faker.letterify(letterString);
    }

    public static String letterify(String letterString, boolean isUpper) {
        return faker.letterify(letterString, isUpper);
    }

    public static String bothify(String string) {
        return faker.bothify(string);
    }

    public static String bothify(String string, boolean isUpper) {
        return faker.bothify(string, isUpper);
    }

    public static String regexify(String regex) {
        return faker.regexify(regex);
    }

    public static RandomService random() {
        return faker.random();
    }

    public static Currency currency() {
        return faker.currency();
    }

    public static Ancient ancient() {
        return faker.ancient();
    }

    public static App app() {
        return faker.app();
    }

    public static Artist artist() {
        return faker.artist();
    }

    public static Avatar avatar() {
        return faker.avatar();
    }

    public static Aviation aviation() {
        return faker.aviation();
    }

    public static Music music() {
        return faker.music();
    }

    public static Name name() {
        return faker.name();
    }

    public static Number number() { return faker.number(); }

    public static Internet internet() {
        return faker.internet();
    }

    public static PhoneNumber phoneNumber() {
        return faker.phoneNumber();
    }

    public static Pokemon pokemon() {
        return faker.pokemon();
    }

    public static Lorem lorem() {
        return faker.lorem();
    }

    public static Address address() {
        return faker.address();
    }

    public static Book book() {
        return faker.book();
    }

    public static Buffy buffy() {
        return faker.buffy();
    }

    public static Business business() {
        return faker.business();
    }

    public static ChuckNorris chuckNorris() {
        return faker.chuckNorris();
    }

    public static Color color() {
        return faker.color();
    }

    public static Commerce commerce() {
        return faker.commerce();
    }

    public static Company company() {
        return faker.company();
    }

    public static Crypto crypto() {
        return faker.crypto();
    }

    public static Hacker hacker() {
        return faker.hacker();
    }

    public static IdNumber idNumber() {
        return faker.idNumber();
    }

    public static Options options() {
        return faker.options();
    }

    public static Code code() {
        return faker.code();
    }

    public static File file() {
        return faker.file();
    }

    public static Finance finance() {
        return faker.finance();
    }

    public static Food food() {
        return faker.food();
    }

    public static ElderScrolls elderScrolls() {
        return faker.elderScrolls();
    }

    public static GameOfThrones gameOfThrones() {
        return faker.gameOfThrones();
    }

    public static DateAndTime date() {
        return faker.date();
    }

    public static Demographic demographic() {
        return faker.demographic();
    }

    public static Dog dog() {
        return faker.dog();
    }

    public static Educator educator() {
        return faker.educator();
    }

    public static SlackEmoji slackEmoji() {
        return faker.slackEmoji();
    }

    public static Shakespeare shakespeare() {
        return faker.shakespeare();
    }

    public static Space space() {
        return faker.space();
    }

    public static Superhero superhero() {
        return faker.superhero();
    }

    public static Bool bool() {
        return faker.bool();
    }

    public static Team team() {
        return faker.team();
    }

    public static Beer beer() {
        return faker.beer();
    }

    public static University university() {
        return faker.university();
    }

    public static Cat cat() {
        return faker.cat();
    }

    public static Stock stock() {
        return faker.stock();
    }

    public static LordOfTheRings lordOfTheRings() {
        return faker.lordOfTheRings();
    }

    public static Zelda zelda() {
        return faker.zelda();
    }

    public static HarryPotter harryPotter() {
        return faker.harryPotter();
    }

    public static RockBand rockBand() {
        return faker.rockBand();
    }

    public static Esports esports() {
        return faker.esports();
    }

    public static Friends friends() {
        return faker.friends();
    }

    public static Hipster hipster() {
        return faker.hipster();
    }

    public static Job job() {
        return faker.job();
    }

    public static TwinPeaks twinPeaks() {
        return faker.twinPeaks();
    }

    public static RickAndMorty rickAndMorty() {
        return faker.rickAndMorty();
    }

    public static Yoda yoda() {
        return faker.yoda();
    }

    public static Matz matz() {
        return faker.matz();
    }

    public static Witcher witcher() {
        return faker.witcher();
    }

    public static DragonBall dragonBall() {
        return faker.dragonBall();
    }

    public static FunnyName funnyName() {
        return faker.funnyName();
    }

    public static HitchhikersGuideToTheGalaxy hitchhikersGuideToTheGalaxy() {
        return faker.hitchhikersGuideToTheGalaxy();
    }

    public static Hobbit hobbit() {
        return faker.hobbit();
    }

    public static HowIMetYourMother howIMetYourMother() {
        return faker.howIMetYourMother();
    }

    public static LeagueOfLegends leagueOfLegends() {
        return faker.leagueOfLegends();
    }

    public static Overwatch overwatch() {
        return faker.overwatch();
    }

    public static Robin robin() {
        return faker.robin();
    }

    public static StarTrek starTrek() {
        return faker.starTrek();
    }

    public static Weather weather() {
        return faker.weather();
    }

    public static Lebowski lebowski() {
        return faker.lebowski();
    }

    public static Medical medical() {
        return faker.medical();
    }

    public static Country country() {
        return faker.country();
    }

    public static Animal animal() {
        return faker.animal();
    }

    public static BackToTheFuture backToTheFuture() {
        return faker.backToTheFuture();
    }

    public static PrincessBride princessBride() {
        return faker.princessBride();
    }

    public static Relationships relationships() {
        return faker.relationships();
    }

    public static Nation nation() {
        return faker.nation();
    }

    public static Dune dune() {
        return faker.dune();
    }

    public static AquaTeenHungerForce aquaTeenHungerForce() {
        return faker.aquaTeenHungerForce();
    }

    public static ProgrammingLanguage programmingLanguage() {
        return faker.programmingLanguage();
    }

    public static String resolve(String key) {
        return faker.resolve(key);
    }

    public static String expression(String expression) {
        return faker.expression(expression);
    }
}
