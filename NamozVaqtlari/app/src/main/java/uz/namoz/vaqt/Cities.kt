package uz.namoz.vaqt

data class City(val name: String, val lat: Double, val lng: Double)

object Cities {
    const val ZONE = "Asia/Tashkent"

    val list = listOf(
        City("Toshkent", 41.2995, 69.2401),
        City("Andijon", 40.7821, 72.3442),
        City("Angren", 41.0167, 70.1436),
        City("Buxoro", 39.7681, 64.4556),
        City("Chirchiq", 41.4689, 69.5822),
        City("Denov", 38.2667, 67.9000),
        City("Farg'ona", 40.3842, 71.7843),
        City("Guliston", 40.4897, 68.7842),
        City("Jizzax", 40.1158, 67.8422),
        City("Kattaqo'rg'on", 39.8989, 66.2561),
        City("Marg'ilon", 40.4711, 71.7247),
        City("Mo'ynoq", 43.7683, 59.0214),
        City("Namangan", 40.9983, 71.6726),
        City("Navoiy", 40.0844, 65.3792),
        City("Nukus", 42.4531, 59.6103),
        City("Olmaliq", 40.8447, 69.5986),
        City("Qarshi", 38.8606, 65.7891),
        City("Qo'qon", 40.5286, 70.9425),
        City("Samarqand", 39.6542, 66.9597),
        City("Shahrisabz", 39.0578, 66.8342),
        City("Termiz", 37.2242, 67.2783),
        City("Urganch", 41.5506, 60.6317),
        City("Xiva", 41.3783, 60.3639),
        City("Zarafshon", 41.5747, 64.2014),
    )
}
